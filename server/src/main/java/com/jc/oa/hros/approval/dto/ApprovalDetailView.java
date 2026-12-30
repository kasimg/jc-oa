package com.jc.oa.hros.approval.dto;

import java.util.List;

/**
 * 审批单详情 = 单据行 + 审批链轨迹 (seq 升序, 含未处理节点 —— 原站 detail 链形一期简化)。
 * hint: 发起回显时的规则提示 (工资考勤全链刀② C3/C9 「请事假有调休余额提示先用调休」; 读详情恒 null)。
 */
public record ApprovalDetailView(
        ApprovalFormView form,
        List<ApprovalStepView> steps,
        String hint) {
}
