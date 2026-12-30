package com.jc.oa.settle.dto;

import java.util.List;

/**
 * GET /api/settleCustomerMonths 出参: 项目开始月至当月逐月倒序 (当月置顶);
 * 已存月 exists/entered=true + total=当月各结算期合计 + periodCount + needsVerify + updatedAt;
 * 未存 false/0/"" (区分未录入与已保存零元: exists=true 且 total="0.00" 为已录零元)。
 * 期间 startOn/endOn: 已存月取实际期间 (存量缺日期留空), 未存月按项目周期预览 (手动指定留空);
 * supplierPayable 只计已结算申请, pendingTotal = 待供应商确认/审批中单列 (草稿/已回退不计);
 * diff 仅在已录月计算 (未录月 null, 不以零元推算);
 * 顶层 customerTotal/supplierPayable/pendingTotal/diff 为项目累计双侧结算汇总;
 * customerCycle 供首页周期设置回显。
 * applyState = 同项目同结算月非草稿申请最新批的批内一致状态词; null=无/仅草稿; ""=批内不一致。
 */
public record SettleCustomerMonthsView(String project, String projectName, Object customerTotal,
        Object supplierPayable, Object pendingTotal, Object diff, SettleCustomerCycleView customerCycle,
        List<MonthRow> months) {

    /** 月份行 (month=YYYY-MM) */
    public record MonthRow(String month, boolean exists, boolean entered, Object total,
            String updatedAt, String applyState, int periodCount, boolean needsVerify,
            String startOn, String endOn, Object supplierPayable, Object pendingTotal, Object diff) {
    }
}
