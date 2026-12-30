package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollArchiveCellSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollArchiveSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollArchiveSourceEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollArchiveMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollFormatGate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 薪资档案写服务 (刀2 V151): 定薪/调薪落版本 (只增不改, 删 = 逻辑删)。
 * 闸: 目标员工在数据范围内 (SAL-1097) → 员工在册在职 (SAL-1059) → 明细逐项存在且金额非负 (SAL-1060)
 * → 同员工同生效日唯一 (SAL-1061); 模板快照取员工当前所属薪资组的挂载模板 (未挂组 = null)。
 * 成功路径落操作记录。
 */
@Service
@RequiredArgsConstructor
public class PayrollArchiveWriteService {

    private final PayrollArchiveMapper archiveMapper;
    private final PayrollQueryService queryService;
    private final PayrollFactory factory;
    private final PayrollOpLogWriteService opLog;
    private final PayrollBatchScopeValidator batchScope;
    private final PayrollArchiveGridValidator gridValidator;
    private final PayrollZoneValidator zoneValidator;

    /** 定薪/调薪合一 (source 分型): 建新版本, 回显版本 id (单人写口, 目标员工须在数据范围内 SAL-1097) */
    @Transactional
    public Long save(PayrollArchiveSaveRequest req) {
        Long employeeId = factory.requireId(req.employeeId());
        batchScope.checkVisible(employeeId);
        zoneValidator.assertEmployeeInCurrentZone(employeeId);
        PayrollEmployeeRefMapper.EmployeeRow employee = requireActiveEmployee(employeeId);
        List<PayrollCalcSupport.ArchiveItem> items = requireItems(req.items());
        LocalDate enableDate = PayrollFormatGate.requireDate(req.enableDate());
        assertDateUnique(employeeId, enableDate);
        PayrollArchiveEntity entity = factory.archive(req, employeeId, groupTemplateOf(employeeId), items);
        archiveMapper.insert(entity);
        opLog.record(PayrollOpModuleEnum.ARCHIVE,
                PayrollArchiveSourceEnum.ADJUST.code() == entity.getSource()
                        ? PayrollOpActionEnum.ADJUST : PayrollOpActionEnum.CREATE,
                OaTexts.text(employee.empName()),
                String.format(PayrollConstants.OP_DETAIL_ENABLE_DATE, enableDate));
        return entity.getId();
    }

    /**
     * 基准表格改一格 (2026-11-27 基准表格刀; 方案 §2.2、D2-D9、D40): 生效日恒为所选月 1 号;
     * 事务内先取员工级 advisory lock, 再「读旧版 → 删同日版 → 插新版」—— 同员工并发改格串行化,
     * 最终恰一版有效且两处修改都在。新版明细 = 截至该月 1 号最新一版 (无则最早一版) 全项
     * + 本次格值 (amount 空 = 去掉该项); 允许清到空明细; 其它生效日版本 (含未来调薪) 不动。
     */
    @Transactional
    public void saveCell(PayrollArchiveCellSaveRequest req) {
        Long employeeId = factory.requireId(req.employeeId());
        Long itemId = factory.requireId(req.itemId());
        batchScope.checkVisible(employeeId);
        zoneValidator.assertEmployeeInCurrentZone(employeeId);
        PayrollEmployeeRefMapper.EmployeeRow employee = requireActiveEmployee(employeeId);
        YearMonth ym = gridValidator.requirePeriod(req.year(), req.month());
        PayrollItemEntity item = gridValidator.requireGridItem(employeeId, itemId);
        BigDecimal amount = gridValidator.requireCellAmount(req.amount(), item.getName());
        archiveMapper.lockArchiveCell(employeeId);
        LocalDate monthStart = ym.atDay(1);
        List<PayrollArchiveEntity> versions = versionsOf(employeeId);
        PayrollArchiveEntity sameDay = versions.stream()
                .filter(v -> monthStart.equals(v.getEnableDate())).findFirst().orElse(null);
        PayrollArchiveEntity base = baseOf(versions, monthStart);
        BigDecimal oldAmount = amountOf(base, itemId);
        LinkedHashMap<Long, BigDecimal> merged = mergedItems(base, itemId, amount);
        if (sameDay != null) {
            PayrollZoneSqlSupport.deleteById(archiveMapper, PayrollArchiveEntity::getId,
                    PayrollArchiveEntity::getZone, sameDay.getId());
        }
        int source = versions.isEmpty()
                ? PayrollArchiveSourceEnum.FIX.code() : PayrollArchiveSourceEnum.ADJUST.code();
        archiveMapper.insert(factory.archiveVersion(employeeId, monthStart, groupTemplateOf(employeeId),
                archiveItemsOf(merged), source, null));
        opLog.record(PayrollOpModuleEnum.ARCHIVE,
                source == PayrollArchiveSourceEnum.ADJUST.code()
                        ? PayrollOpActionEnum.ADJUST : PayrollOpActionEnum.CREATE,
                OaTexts.text(employee.empName()),
                String.format(PayrollConstants.OP_DETAIL_EDIT_VALUE_TRACK,
                        OaTexts.text(item.getName()), amountText(oldAmount), amountText(amount)));
    }

    /** 删版本 (逻辑删; 已生成计薪单的列值是快照不受影响, 同模板列快照口径; 单人写口 SAL-1097) */
    @Transactional
    public void delete(PayrollIdRequest req) {
        PayrollArchiveEntity version = PayrollErrorCode.ARCHIVE_NOT_FOUND.require(
                PayrollZoneSqlSupport.selectById(archiveMapper, PayrollArchiveEntity::getId,
                        PayrollArchiveEntity::getZone, factory.requireId(req.id())));
        batchScope.checkVisible(version.getEmployeeId());
        PayrollZoneSqlSupport.deleteById(archiveMapper, PayrollArchiveEntity::getId,
                PayrollArchiveEntity::getZone, version.getId());
        opLog.record(PayrollOpModuleEnum.ARCHIVE, PayrollOpActionEnum.DELETE,
                OaTexts.text(queryService.employeeNameOf(version.getEmployeeId())),
                String.format(PayrollConstants.OP_DETAIL_ENABLE_DATE, version.getEnableDate()));
    }

    /** 在册在职闸 (work_status≠4; 查无员工 SAL-1030 / 已离职 SAL-1059 词面分立) */
    private PayrollEmployeeRefMapper.EmployeeRow requireActiveEmployee(Long employeeId) {
        PayrollEmployeeRefMapper.EmployeeRow row = queryService.employeeRowOf(employeeId);
        if (row == null) {
            throw PayrollErrorCode.EMPLOYEE_NOT_FOUND.of(OaTexts.text(employeeId));
        }
        if (row.workStatus() == PayrollConstants.EMPLOYEE_STATUS_LEFT) {
            throw PayrollErrorCode.ARCHIVE_EMPLOYEE_INVALID.of(OaTexts.text(row.empName()));
        }
        return row;
    }

    /** 明细闸: 逐项存在 + 金额非负 (SAL-1060); 保请求序 */
    private List<PayrollCalcSupport.ArchiveItem> requireItems(
            List<PayrollArchiveSaveRequest.ArchiveItemInput> inputs) {
        List<PayrollCalcSupport.ArchiveItem> items = new ArrayList<>();
        for (PayrollArchiveSaveRequest.ArchiveItemInput input : inputs) {
            Long itemId = factory.requireId(input.itemId());
            PayrollItemEntity item = PayrollErrorCode.ARCHIVE_ITEMS_INVALID
                    .require(queryService.findItemOrNull(itemId));
            BigDecimal amount = input.amount() == null ? BigDecimal.ZERO : input.amount();
            if (amount.signum() < 0 || amount.compareTo(PayrollConstants.AMOUNT_MAX) > 0) {
                throw PayrollErrorCode.ARCHIVE_ITEMS_INVALID.of(OaTexts.text(item.getName()),
                        PayrollConstants.AMOUNT_MAX.toPlainString());
            }
            items.add(new PayrollCalcSupport.ArchiveItem(itemId,
                    amount.setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP)));
        }
        return items;
    }

    /** 同员工同生效日唯一 (SAL-1061) */
    private void assertDateUnique(Long employeeId, LocalDate enableDate) {
        PayrollArchiveEntity hit = archiveMapper.selectOne(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollArchiveEntity>lambdaQuery()
                .eq(PayrollArchiveEntity::getEmployeeId, employeeId)
                .eq(PayrollArchiveEntity::getEnableDate, enableDate)
                .last(OaConstants.SQL_LIMIT_ONE), PayrollArchiveEntity::getZone));
        if (hit != null) {
            throw PayrollErrorCode.ARCHIVE_DATE_DUPLICATED.of(enableDate.toString());
        }
    }

    /** 员工当前考勤组的薪资配置挂载模板 (未挂考勤组/该组无配置 = null; 考勤组停用仍取 —— 档案快照口径同停用项目可引用) */
    private Long groupTemplateOf(Long employeeId) {
        Long attGroupId = queryService.attGroupOfEmployee(employeeId);
        if (attGroupId == null) {
            return null;
        }
        PayrollGroupEntity group = queryService.findGroupByAttendanceGroupId(attGroupId);
        return group == null ? null : group.getTemplateId();
    }

    /** 员工全部未删版本 (enableDate/id 升序: 末位即「≤某日最新」候选) */
    private List<PayrollArchiveEntity> versionsOf(Long employeeId) {
        return archiveMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollArchiveEntity>lambdaQuery()
                .eq(PayrollArchiveEntity::getEmployeeId, employeeId)
                .orderByAsc(PayrollArchiveEntity::getEnableDate)
                .orderByAsc(PayrollArchiveEntity::getId), PayrollArchiveEntity::getZone));
    }

    /** 底版 = 生效日 ≤ 月 1 号最新一版; 无则最早一版 (可能未来生效, 方案 D4 同口径) */
    private static PayrollArchiveEntity baseOf(List<PayrollArchiveEntity> versions, LocalDate monthStart) {
        PayrollArchiveEntity base = null;
        for (PayrollArchiveEntity version : versions) {
            if (!version.getEnableDate().isAfter(monthStart)) {
                base = version;
            }
        }
        return base != null ? base : (versions.isEmpty() ? null : versions.get(0));
    }

    /** 版本内某项目金额 (无该项目 = null) */
    private static BigDecimal amountOf(PayrollArchiveEntity version, Long itemId) {
        if (version == null) {
            return null;
        }
        for (PayrollCalcSupport.ArchiveItem item : PayrollCalcSupport.readArchiveItems(version.getItemValues())) {
            if (item.itemId() == itemId) {
                return item.amount();
            }
        }
        return null;
    }

    /** 覆盖合并 (底版明细保序 ∪ {本次项}; amount 空 = 去掉该项 → 允许空明细) */
    private static LinkedHashMap<Long, BigDecimal> mergedItems(PayrollArchiveEntity base, Long itemId,
            BigDecimal amount) {
        LinkedHashMap<Long, BigDecimal> merged = new LinkedHashMap<>();
        if (base != null) {
            for (PayrollCalcSupport.ArchiveItem item : PayrollCalcSupport.readArchiveItems(base.getItemValues())) {
                merged.put(item.itemId(), item.amount());
            }
        }
        if (amount == null) {
            merged.remove(itemId);
        } else {
            merged.put(itemId, amount);
        }
        return merged;
    }

    /** 合并表 → 档案明细形状 (写库单源 ArchiveItem) */
    private static List<PayrollCalcSupport.ArchiveItem> archiveItemsOf(LinkedHashMap<Long, BigDecimal> merged) {
        List<PayrollCalcSupport.ArchiveItem> items = new ArrayList<>();
        merged.forEach((itemId, amount) -> items.add(new PayrollCalcSupport.ArchiveItem(itemId, amount)));
        return items;
    }

    /** 操作记录词面: 金额 toPlainString, 空值走 OaTexts.text 兜空串 */
    private static String amountText(BigDecimal amount) {
        return OaTexts.text(amount == null ? null : amount.toPlainString());
    }
}
