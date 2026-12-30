package com.jc.oa.hros.approval.dto;

/**
 * 补卡月度用量 (发起页「本月已补 N/M 次」读面; 与 {@code ApprovalPatchCardRuleValidator} 闸同源口径):
 * used = 补卡日期所在自然月内审批中 + 已通过的单数; limit = 员工考勤组上限优先、未配落全局参数
 * (0 = 不限 —— 前端此时只显示已补次数)。
 */
public record ApprovalPatchCardUsageView(int used, int limit) {
}