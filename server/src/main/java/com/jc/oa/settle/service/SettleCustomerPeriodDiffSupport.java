package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 客户结算期字段差异 (ticket 03): 生成统一业务时间线前后值与「敏感字段是否变化」判定。
 * 金额/日期/归属月/明细 (含备注与增删行) 变化或无原因不可提交; 结算说明变化免原因但仍留前后值。
 */
public final class SettleCustomerPeriodDiffSupport {

    public static final String DEFAULT_CREATE_REASON = "新建客户结算期";

    /** 头行关键字段快照 */
    public record HeadSnap(String month, LocalDate startOn, LocalDate endOn, String mode,
            BigDecimal total) {
    }

    /** 明细行关键字段快照 (effective 不含备注, full 含备注; 含系数/奖惩/最终金额) */
    public record LineSnap(String key, String qty, String ar, String amount, int coef,
            String bonus, String finalAmount, String remark) {
    }

    /** 差异结果: changes 供时间线; sensitiveChanged 决定原因必填; anyChanged 决定是否落库 */
    public record ChangeSet(List<TrailFieldChangeInput> changes, boolean sensitiveChanged,
            boolean anyChanged) {
    }

    private SettleCustomerPeriodDiffSupport() {
    }

    /** 结算说明 (非敏感字段): 变化即追加前后值并触发留痕, 但免更正原因 */
    public static ChangeSet withHeadRemark(ChangeSet base, String beforeRemark, String afterRemark) {
        String before = OaTexts.text(beforeRemark);
        String after = OaTexts.text(afterRemark);
        if (before.equals(after)) {
            return base;
        }
        List<TrailFieldChangeInput> changes = new ArrayList<>(base.changes());
        changes.add(TrailFieldChangeInput.of("remark", "结算说明", before, after));
        return new ChangeSet(changes, base.sensitiveChanged(), true);
    }

    /** 新建差异 (before 为空, 原因默认「新建客户结算期」) */
    public static ChangeSet create(HeadSnap after, List<LineSnap> lines) {
        List<TrailFieldChangeInput> changes = new ArrayList<>();
        changes.add(TrailFieldChangeInput.of("attribution_month", "归属月", "", after.month()));
        changes.add(TrailFieldChangeInput.of("start_on", "开始日期", "", dateText(after.startOn())));
        changes.add(TrailFieldChangeInput.of("end_on", "结束日期", "", dateText(after.endOn())));
        changes.add(TrailFieldChangeInput.of("settlement_mode", "录入方式", "",
                SettleCustomerPeriodMapping.modeLabel(after.mode())));
        changes.add(TrailFieldChangeInput.of("amount", "金额", "0.00", money(after.total())));
        changes.add(TrailFieldChangeInput.of("lines", "计价明细", "", fullDigest(lines)));
        return new ChangeSet(changes, true, true);
    }

    /** 更正差异: 仅保留变化字段; 敏感变化 = 归属月/日期/金额/录入方式/明细 (含备注) 变化 */
    public static ChangeSet diff(HeadSnap before, HeadSnap after, List<LineSnap> beforeLines,
            List<LineSnap> afterLines) {
        List<TrailFieldChangeInput> changes = new ArrayList<>();
        boolean sensitive = false;
        if (!Objects.equals(before.month(), after.month())) {
            changes.add(TrailFieldChangeInput.of("attribution_month", "归属月", before.month(), after.month()));
            sensitive = true;
        }
        if (!Objects.equals(before.startOn(), after.startOn())) {
            changes.add(TrailFieldChangeInput.of("start_on", "开始日期",
                    dateText(before.startOn()), dateText(after.startOn())));
            sensitive = true;
        }
        if (!Objects.equals(before.endOn(), after.endOn())) {
            changes.add(TrailFieldChangeInput.of("end_on", "结束日期",
                    dateText(before.endOn()), dateText(after.endOn())));
            sensitive = true;
        }
        sensitive |= appendModeChange(changes, before.mode(), after.mode());
        if (money(before.total()).compareTo(money(after.total())) != 0) {
            changes.add(TrailFieldChangeInput.of("amount", "金额",
                    money(before.total()), money(after.total())));
            sensitive = true;
        }
        boolean linesChanged = !fullDigest(beforeLines).equals(fullDigest(afterLines));
        if (linesChanged) {
            sensitive = true;
            changes.add(TrailFieldChangeInput.of("lines", "计价明细",
                    fullDigest(beforeLines), fullDigest(afterLines)));
        }
        return new ChangeSet(changes, sensitive, sensitive || linesChanged);
    }

    /** 录入方式变化追加前后值 (正常化后比较; 变化即敏感) */
    private static boolean appendModeChange(List<TrailFieldChangeInput> changes,
            String beforeMode, String afterMode) {
        String before = SettleCustomerPeriodMapping.modeOf(beforeMode);
        String after = SettleCustomerPeriodMapping.modeOf(afterMode);
        if (before.equals(after)) {
            return false;
        }
        changes.add(TrailFieldChangeInput.of("settlement_mode", "录入方式",
                SettleCustomerPeriodMapping.modeLabel(before),
                SettleCustomerPeriodMapping.modeLabel(after)));
        return true;
    }

    /** 明细完整摘要 (含备注; 用于时间线前后值) */
    public static String fullDigest(List<LineSnap> lines) {
        List<String> parts = new ArrayList<>();
        for (LineSnap line : lines == null ? List.<LineSnap>of() : lines) {
            parts.add(String.join("|", OaTexts.text(line.key()), OaTexts.text(line.qty()),
                    OaTexts.text(line.ar()), OaTexts.text(line.amount()),
                    String.valueOf(line.coef()), OaTexts.text(line.bonus()),
                    OaTexts.text(line.finalAmount()), OaTexts.text(line.remark())));
        }
        return String.join("\n", parts);
    }

    private static String dateText(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    private static String money(BigDecimal value) {
        return com.jc.oa.common.base.OaMoneyUtils.moneyText(value);
    }

}
