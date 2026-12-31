package com.jc.oa.settle.dto;

import java.util.List;

/**
 * PM 视角结算聚合 (GET /api/settleProjectSummary): 项目 → 客户环节 → 执行环节的供应商侧树;
 * 不含任何客户结算字段 (客户字段只在 {@link SettleBizSummaryView})。
 * supplierTotal/supplierPayable = 同月已结算申请金额之和; pendingTotal = 审批中待结算单列;
 * otherPayable = 其他应付 (已终审项目报销按费用归属月计); payable = supplierPayable + otherPayable。
 */
public record SettleProjectSummaryView(String project, String projectName, String month,
        Object supplierTotal, List<Group> groups, Object supplierPayable, Object pendingTotal,
        Object otherPayable, Object payable) {

    /** 客户环节组 (分组顺序 = 项目 customer_stage_ids 顺序; 未归类组 id 空/名「未归类」) */
    public record Group(String customerStageId, String customerStageName, Object supplierAmount,
            List<Stage> stages, Object pendingAmount) {
    }

    /** 执行环节行 (组内顺序 = 来源行与环节序; sourceId/sourceLabel 标明来源归属, 不含客户报价明细) */
    public record Stage(String stage, Object supplierAmount, List<SupLine> supplierLines,
            Object pendingAmount, String sourceId, String sourceLabel) {
    }

    /** 供应商明细行 (同项目同月所有已结算申请; 金额 = ROUND(amount×coef/100)+bonus) */
    public record SupLine(String sup, String supplierName, String applyCode, String type, String unit,
            Object qty, Object price, Object amount) {
    }
}
