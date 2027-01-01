package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.PayrollEngineErrorCode;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemFixedModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.DailySettleRow;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 月度计薪单规则闸 (红线 I 节 24: 多行规则判断外置): 批态/锁月/改值列/金额/模板展开/在职组员/幂等。
 * 错误出口全走 PayrollErrorCode, 闸序与原 service 方法体内判断顺序一致。
 */
@Component
@RequiredArgsConstructor
public class PayrollMonthlyValidator {

    private final PayrollMonthlyQueryService monthlyQueryService;
    private final PayrollQueryService queryService;
    private final PayrollItemValidator itemValidator;
    private final PayrollItemStatConfigValidator statConfigValidator;
    private final PayrollDailySettleContextQuery settleQuery;

    /** 确认批态闸 (整批不半锁): 已含锁定批拒 SAL-1043 → 非全「已计算」拒 SAL-1042 (须先算齐) */
    public void checkConfirmBatch(List<PayrollMonthlyEntity> rows) {
        if (rows.stream().anyMatch(r -> r.getStatus() == PayrollMonthlyStatusEnum.LOCKED.code())) {
            throw PayrollErrorCode.MONTHLY_LOCKED.of();
        }
        if (rows.stream().anyMatch(r -> r.getStatus() != PayrollMonthlyStatusEnum.CALCULATED.code())) {
            throw PayrollErrorCode.MONTHLY_CONFIRM_NOT_CALCULATED.of();
        }
    }

    /** 取消确认整批锁定闸: 任一行非「已确认锁定」即拒 SAL-1051 (报首个偏离态) */
    public void checkAllLocked(List<PayrollMonthlyEntity> rows) {
        if (rows.stream().anyMatch(r -> r.getStatus() != PayrollMonthlyStatusEnum.LOCKED.code())) {
            throw PayrollErrorCode.MONTHLY_STATUS_INVALID.of(
                    PayrollMonthlyStatusEnum.textOf(rows.stream()
                            .map(PayrollMonthlyEntity::getStatus)
                            .filter(s -> s != PayrollMonthlyStatusEnum.LOCKED.code())
                            .findFirst().orElse(null)));
        }
    }

    /** 日报结算锁定前核对 (V287 SAL-1129/1130): 无 kind 16 列 / 早于起算月跳过;
     *  该月结算未确认拒 SAL-1130; 逐行 kind 16 列实际值 (覆盖取 origAmount) 与已确认结算合计比对,
     *  不一致拒 SAL-1129 列名单 (姓名 列值 X / 结算 Y, 超量截断) */
    public void checkDailyReportSettled(long attGroupId, List<PayrollMonthlyEntity> rows) {
        if (rows.isEmpty() || rows.stream().noneMatch(PayrollMonthlyValidator::hasDailyReportColumn)) {
            return;
        }
        YearMonth ym = YearMonth.of(rows.get(0).getStatYear(), rows.get(0).getStatMonth());
        if (ym.isBefore(settleQuery.settleStartMonth())) {
            return;
        }
        if (!settleQuery.settledConfirmed(attGroupId, ym)) {
            throw PayrollEngineErrorCode.MONTHLY_DAILY_SETTLE_UNCONFIRMED.of();
        }
        Map<Long, BigDecimal> totals = settleQuery.settleRows(attGroupId, ym).stream()
                .collect(Collectors.toMap(DailySettleRow::employeeId, DailySettleRow::totalAmount));
        List<String> mismatched = mismatchedRows(rows, totals);
        if (!mismatched.isEmpty()) {
            throw PayrollEngineErrorCode.MONTHLY_DAILY_SETTLE_MISMATCH.of(listText(mismatched));
        }
    }

    /** 逐行列值 vs 结算比对 (覆盖取 origAmount; 结算查无 = 0); 输出「姓名 列值 X / 结算 Y」 */
    private List<String> mismatchedRows(List<PayrollMonthlyEntity> rows, Map<Long, BigDecimal> totals) {
        List<String> out = new ArrayList<>();
        for (PayrollMonthlyEntity row : rows) {
            Column column = dailyReportColumnOf(row);
            if (column == null) {
                continue;
            }
            BigDecimal columnValue = PayrollCalcSupport.money(
                    column.origAmount() != null ? column.origAmount() : column.amount());
            BigDecimal settleValue = PayrollCalcSupport.money(OaTexts.nvl(totals.get(row.getEmployeeId())));
            if (columnValue.compareTo(settleValue) != 0) {
                out.add(String.format(PayrollEngineConstants.GATE_DAILY_SETTLE_MISMATCH_LINE,
                        OaTexts.text(queryService.employeeNameOf(row.getEmployeeId())),
                        columnValue.toPlainString(), settleValue.toPlainString()));
            }
        }
        return out;
    }

    private static boolean hasDailyReportColumn(PayrollMonthlyEntity row) {
        return dailyReportColumnOf(row) != null;
    }

    /** 本单 kind 16 列 (快照列序首个; 模板同类型重复已由 SAL-1118 拦) */
    private static Column dailyReportColumnOf(PayrollMonthlyEntity row) {
        for (Column column : PayrollCalcSupport.readColumns(row.getItemValues())) {
            if (PayrollItemValueKindEnum.ofCode(column.valueKind())
                    == PayrollItemValueKindEnum.DAILY_REPORT_DEDUCT) {
                return column;
            }
        }
        return null;
    }

    /** 名单文案 (超 LIST_LIMIT 截断「…等 N 人」) */
    private static String listText(List<String> blocked) {
        int limit = PayrollEngineConstants.LIST_LIMIT;
        String head = String.join(PayrollEngineConstants.LIST_JOIN,
                blocked.subList(0, Math.min(blocked.size(), limit)));
        return blocked.size() > limit
                ? String.format(PayrollEngineConstants.LIST_MORE, head, blocked.size()) : head;
    }

    /** 改值锁月闸: 已确认锁定拒改值 (SAL-1043, 决策基线2) */
    public void checkNotLocked(PayrollMonthlyEntity monthly) {
        if (monthly.getStatus() != null && monthly.getStatus() == PayrollMonthlyStatusEnum.LOCKED.code()) {
            throw PayrollErrorCode.MONTHLY_LOCKED.of();
        }
    }

    /** 改值列闸: 列不在快照拒 SAL-1046 → 派生列只读拒 SAL-1045 (可改判据 = monthlyEditable;
     *  手填位已退役 V287, 引擎列改值走覆盖贴片); 返回命中下标 */
    public int requireEditableColumnAt(List<Column> columns, Long itemId) {
        int at = -1;
        for (int i = 0; i < columns.size(); i++) {
            if (columns.get(i).itemId() == itemId) {
                at = i;
                break;
            }
        }
        if (at < 0) {
            throw PayrollErrorCode.MONTHLY_COLUMN_MISSING.of(String.valueOf(itemId));
        }
        Column target = columns.get(at);
        PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(target.valueKind());
        if (kind != null && !kind.monthlyEditable()) {
            throw PayrollErrorCode.MONTHLY_COLUMN_DERIVED_READONLY.of(target.itemName());
        }
        return at;
    }

    /** 基准值格写侧闸 (D11/D12/D20): 判据按项目当前开关现查 —— 快照为固定值 (kind 空视为固定值) 且
     *  项目查无或 kind 固定值 + fixedValueMode 空/1 (基准值) 拒 SAL-1124; 每月手填/非固定值放行 */
    public void checkFixedBaseEditable(Column target) {
        if (!isFixedValueKind(target.valueKind())) {
            return;
        }
        PayrollItemEntity item = queryService.findItemOrNull(target.itemId());
        if (item == null) {
            throw PayrollErrorCode.MONTHLY_BASE_VALUE_LOCKED.of(target.itemName());
        }
        if (!isFixedValueKind(item.getValueKind()) || !isBaseFixedMode(item)) {
            return;
        }
        throw PayrollErrorCode.MONTHLY_BASE_VALUE_LOCKED.of(target.itemName());
    }

    /** 快照/项目类型空归固定值 (存量行 kind 空口径), 非固定值放行 */
    private static boolean isFixedValueKind(Integer raw) {
        PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(raw);
        return kind == null || kind == PayrollItemValueKindEnum.FIXED_VALUE;
    }

    /** fixedValueMode 空/1 = 基准值锁定; 每月手填放行 */
    private static boolean isBaseFixedMode(PayrollItemEntity item) {
        return item.getFixedValueMode() == null
                || item.getFixedValueMode() == PayrollItemFixedModeEnum.BASE.code();
    }

    /** 改值金额闸: 非负 + NUMERIC(12,2) 列宽内 (越界 SAL-1047); 返回分位规整值 */
    public BigDecimal requireAmount(BigDecimal raw) {
        if (raw.signum() < 0 || raw.compareTo(PayrollConstants.AMOUNT_MAX) > 0) {
            throw PayrollErrorCode.MONTHLY_AMOUNT_INVALID.of(raw.toPlainString(),
                    PayrollConstants.AMOUNT_MAX.toPlainString());
        }
        return raw.setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP);
    }

    /** 恢复贴片闸 (C-2): 目标列无覆盖贴片拒 SAL-1121 (重复恢复兜底) */
    public void checkPatchPresent(Column target) {
        if (!Boolean.TRUE.equals(target.overridden())) {
            throw PayrollErrorCode.MONTHLY_PATCH_MISSING.of(target.itemName());
        }
    }

    /** 员工数据范围闸 (C-2 网格留痕读; visible=null = 无范围限制放行, 不在范围折 SAL-1044 同详情口径) */
    public void checkEmployeeVisible(Long employeeId, Set<Long> visible) {
        if (visible != null && !visible.contains(employeeId)) {
            throw PayrollErrorCode.MONTHLY_NOT_FOUND.of();
        }
    }

    /** 绑定考勤组启用闸 (V291 合组刀): 考勤组停用/已删/未绑拒生成与计算 SAL-1048 */
    public void checkGroupEnabled(PayrollGroupEntity group) {
        if (!queryService.attGroupEnabledOf(group)) {
            throw PayrollErrorCode.MONTHLY_GROUP_DISABLED.of();
        }
    }

    /** 模板列展开闸 (第一刀口径⑥): 展开后可用列为空拒 SAL-1050 → 同一引擎类型多列拒 SAL-1118
     *  (模板保存已拦; 项目改类型后的存量模板在生成时兜底) → 统计列源项目须在当月模板列
     *  (缺 = SAL-1122, 指名; 模板保存不拦, 照停用不拦快照现状) */
    public void checkTemplateItems(List<PayrollItemEntity> items) {
        if (items.isEmpty()) {
            throw PayrollErrorCode.MONTHLY_TEMPLATE_EMPTY.of();
        }
        itemValidator.checkUniqueEngineKinds(items);
        statConfigValidator.checkStatSources(items);
    }

    /** 可进单组员闸与生成幂等闸随 V292「生成」下线退役 (SAL-1040/1041 码位保留不复用) */

    /** 批取单闸 (确认/取消确认前必有无单拒 SAL-1049; 计算路径空批不拒, D19);
     *  返回期内快照内全部单 (D29 计薪圈人只认考勤组封账名单快照, 快照外遗留行不参与本批) */
    public List<PayrollMonthlyEntity> requireBatch(PayrollGroupEntity group, int year, int month) {
        List<PayrollMonthlyEntity> rows = monthlyQueryService.snapshotBatchRows(group.getId(),
                group.getAttGroupId(), year, month);
        if (rows.isEmpty()) {
            throw PayrollErrorCode.MONTHLY_BATCH_EMPTY.of();
        }
        return rows;
    }

    /** 计算前置/封账复核/解封通知闸随 V292 移至 PayrollGroupMonthGateValidator */
}
