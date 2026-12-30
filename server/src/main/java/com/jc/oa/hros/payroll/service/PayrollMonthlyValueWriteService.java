package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyDetailView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyEditValueRequest;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyRevertRequest;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyEditSourceEnum;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月度计薪单人工改值写服务 (C-2 贴片刀; Checkstyle 拆件 —— 改值/恢复面从 PayrollMonthlyWriteService
 * 分出, 状态机面留原类): editValue 按列能力位分流 —— 固定列/个税手填列 = 持久值直改 (回 1 待计算
 * dirty, 强制重算后才可确认〔自研定案〕), 引擎列 (stage 1) = 覆盖贴片 (状态不动 + 派生面即时刷新,
 * 定案 14; 手填位随类型 7 收口退役 V287, 引擎列改值一律贴片), 个税手填列 (1b 刀) = 直写 + 派生面
 * 即时刷新 (状态不动, tax_amount 即手填值); revertValue 撤贴片回原计算值 (无贴片拒 SAL-1121)。
 * 三来源 (direct/override/revert) 全落行级留痕表 (V240, 值变即落痕不抵消), opLog detail
 * 升级「旧值→新值」; 锁定月拒 SAL-1043 / 作用员工数据范围 SAL-1097 既有闸不动。
 */
@Service
@RequiredArgsConstructor
public class PayrollMonthlyValueWriteService {

    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollQueryService queryService;
    private final PayrollMonthlyQueryService monthlyQueryService;
    private final PayrollFactory factory;
    private final PayrollOpLogWriteService opLog;
    private final PayrollMonthlyValidator monthlyValidator;
    private final PayrollBatchScopeValidator batchScope;
    private final PayrollMonthlyCalculateWriteService calculateWriteService;
    private final PayrollMonthlyEditLogWriteService editLogWriter;

    /** 人工改值 (分流闸链): 数据范围 → 锁定拒 → 列存在/可改闸 → 基准值锁格闸 → 金额闸 → 直改 or 贴片; 回显详情 */
    @Transactional
    public PayrollMonthlyDetailView editValue(PayrollMonthlyEditValueRequest req) {
        PayrollMonthlyEntity monthly = requireVisibleMonthly(req.monthlyId());
        Long itemId = factory.requireId(req.itemId());
        List<Column> columns = new ArrayList<>(PayrollCalcSupport.readColumns(monthly.getItemValues()));
        int at = monthlyValidator.requireEditableColumnAt(columns, itemId);
        monthlyValidator.checkFixedBaseEditable(columns.get(at));
        BigDecimal value = monthlyValidator.requireAmount(req.amount());
        PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(columns.get(at).valueKind());
        if (kind != null && kind.computed()) {
            // V287 手填位退役: 引擎列改值一律覆盖贴片 (类型 7 与其它引擎列同语义)
            return patchValue(monthly, columns, at, value);
        }
        if (kind == PayrollItemValueKindEnum.TAX) {
            // 1b 刀: 个税手填值直接决定 tax_amount, 手填即刷新派生面 (不回待计算: 税额是财务申报给定的事实)
            return taxValue(monthly, columns, at, value);
        }
        return directValue(monthly, columns, at, value);
    }

    /** 覆盖贴片恢复 (定案 14 可恢复): 撤贴片回原计算值 + 派生面即时刷新; 无贴片拒 SAL-1121; 留痕 revert */
    @Transactional
    public PayrollMonthlyDetailView revertValue(PayrollMonthlyRevertRequest req) {
        PayrollMonthlyEntity monthly = requireVisibleMonthly(req.monthlyId());
        Long itemId = factory.requireId(req.itemId());
        List<Column> columns = new ArrayList<>(PayrollCalcSupport.readColumns(monthly.getItemValues()));
        int at = monthlyValidator.requireEditableColumnAt(columns, itemId);
        Column target = columns.get(at);
        monthlyValidator.checkPatchPresent(target);
        BigDecimal oldAmount = PayrollCalcSupport.money(target.amount());
        Column reverted = target.withRevert();
        columns.set(at, reverted);
        refreshAndStore(monthly, columns);
        editLogWriter.record(monthly, target, oldAmount, reverted.amount(),
                PayrollMonthlyEditSourceEnum.REVERT, PayrollConstants.EDIT_REVERT_REASON_RESTORE);
        recordEditOpLog(monthly, target.itemName(), oldAmount, reverted.amount());
        return monthlyQueryService.monthlyDetail(monthly.getId());
    }

    /** 取单闸链: id 解析 → 查无 SAL-1044 → 员工数据范围 SAL-1097 → 锁定拒 SAL-1043 */
    private PayrollMonthlyEntity requireVisibleMonthly(String rawMonthlyId) {
        PayrollMonthlyEntity monthly = PayrollErrorCode.MONTHLY_NOT_FOUND.require(
                monthlyQueryService.findMonthlyOrNull(factory.requireId(rawMonthlyId)));
        batchScope.checkVisible(monthly.getEmployeeId());
        monthlyValidator.checkNotLocked(monthly);
        return monthly;
    }

    /** 固定列/手填部分持久值直改 (既有语义): 快照重写并回「待计算」; 留痕 direct */
    private PayrollMonthlyDetailView directValue(PayrollMonthlyEntity monthly, List<Column> columns,
            int at, BigDecimal value) {
        Column target = columns.get(at);
        BigDecimal oldAmount = PayrollCalcSupport.money(target.amount());
        columns.set(at, target.withEdit(value));
        monthly.setItemValues(PayrollCalcSupport.writeColumns(columns));
        monthly.setStatus(PayrollMonthlyStatusEnum.PENDING.code());
        PayrollZoneSqlSupport.updateById(monthlyMapper, monthly, PayrollMonthlyEntity::getId, PayrollMonthlyEntity::getZone);
        editLogWriter.record(monthly, target, oldAmount, value, PayrollMonthlyEditSourceEnum.DIRECT, null);
        recordEditOpLog(monthly, target.itemName(), oldAmount, value);
        return monthlyQueryService.monthlyDetail(monthly.getId());
    }

    /** 引擎列覆盖贴片 (定案 14): 生效值 = 覆盖值, 原计算值留档; 不回待计算 (回 1 会被确认闸拦,
     *  微调后直接确认是定案流程) + 派生面即时刷新; 留痕 override */
    private PayrollMonthlyDetailView patchValue(PayrollMonthlyEntity monthly, List<Column> columns,
            int at, BigDecimal value) {
        Column target = columns.get(at);
        BigDecimal oldAmount = PayrollCalcSupport.money(target.amount());
        columns.set(at, target.withOverride(value));
        refreshAndStore(monthly, columns);
        editLogWriter.record(monthly, target, oldAmount, value, PayrollMonthlyEditSourceEnum.OVERRIDE, null);
        recordEditOpLog(monthly, target.itemName(), oldAmount, value);
        return monthlyQueryService.monthlyDetail(monthly.getId());
    }

    /** 个税手填 (1b 刀): 写快照 + 派生面即时刷新 (tax_amount = 手填值), 状态不动; 留痕 direct */
    private PayrollMonthlyDetailView taxValue(PayrollMonthlyEntity monthly, List<Column> columns,
            int at, BigDecimal value) {
        Column target = columns.get(at);
        BigDecimal oldAmount = PayrollCalcSupport.money(target.amount());
        columns.set(at, target.withEdit(value));
        refreshAndStore(monthly, columns);
        editLogWriter.record(monthly, target, oldAmount, value, PayrollMonthlyEditSourceEnum.DIRECT, null);
        recordEditOpLog(monthly, target.itemName(), oldAmount, value);
        return monthlyQueryService.monthlyDetail(monthly.getId());
    }

    /** 贴片路径落库 (派生面刷新先于快照写; 状态不动) */
    private void refreshAndStore(PayrollMonthlyEntity monthly, List<Column> columns) {
        calculateWriteService.refreshDerivedAfterPatch(monthly, columns);
        monthly.setItemValues(PayrollCalcSupport.writeColumns(columns));
        PayrollZoneSqlSupport.updateById(monthlyMapper, monthly, PayrollMonthlyEntity::getId, PayrollMonthlyEntity::getZone);
    }

    /** 改值/恢复 opLog (操作记录页词面层; 行级结构化痕在 PayrollMonthlyEditLogWriteService) */
    private void recordEditOpLog(PayrollMonthlyEntity monthly, String itemName,
            BigDecimal oldAmount, BigDecimal newAmount) {
        opLog.record(PayrollOpModuleEnum.MONTHLY, PayrollOpActionEnum.EDIT_VALUE,
                OaTexts.text(employeeName(monthly.getEmployeeId())),
                String.format(PayrollConstants.OP_DETAIL_EDIT_VALUE_TRACK, itemName,
                        oldAmount.toPlainString(), newAmount.toPlainString()));
    }

    /** 员工名快照 (操作记录 target; 查无折空串) */
    private String employeeName(Long employeeId) {
        return OaTexts.text(queryService.employeeNameOf(employeeId));
    }
}
