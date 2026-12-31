package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 商务视角结算聚合 (GET /api/settleBizSummary): 同 PM 树 + 顶层/组/执行环节客户侧字段;
 * customerEntered=false 时客户金额/差额恒 null、customerLines=[]; true 时无行即 0。
 * 统一口径: customerTotal/receivable = 项目应收; supplierPayable = 已结算供应商应付;
 * pendingTotal = 审批中待结算 (单列); otherPayable = 已终审项目报销按归属月计; payable = 项目应付;
 * dualDiff = 项目应收 − 供应商应付; balance = 项目应收 − 项目应付。
 */
public record SettleBizSummaryView(String project, String projectName, String month,
        Object supplierTotal, List<Group> groups, boolean customerEntered, Object customerTotal,
        Object diff, Object supplierPayable, Object pendingTotal, Object otherPayable, Object payable,
        Object receivable, Object dualDiff, Object balance) {

    /** 客户环节组 (customerStageId 空 + customerStageName「未归类」= 未归属组) */
    public record Group(String customerStageId, String customerStageName, Object supplierAmount,
            Object customerAmount, Object diff, List<Stage> stages, Object pendingAmount) {
    }

    /** 执行环节行 (含客户侧金额/差额/客户明细; sourceId/sourceLabel 标明来源客户计价行, 同名工序可区分) */
    public record Stage(String stage, Object supplierAmount, Object customerAmount, Object diff,
            List<SettleProjectSummaryView.SupLine> supplierLines, List<CustomerLine> customerLines,
            Object pendingAmount, String sourceId, String sourceLabel) {
    }

    /** 客户明细行 (来自客户结算快照) */
    public record CustomerLine(String type, String unit, Object qty, Object ar, Object amount,
            String remark) {
    }
}
