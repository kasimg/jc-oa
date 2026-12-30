package com.jc.oa.demand.dto;

/**
 * 需求流水单条出参 ({at, action, actionText, fromStatus, toStatus, operator, adminOverride, note})。
 *
 * <p>action 码 → 文案由 {@code DemandLogActionEnum} 译出; from/to 状态码原值下发 (前端
 * 时间线只展示文案, 不参与判定); adminOverride = admin 代操作标记。</p>
 */
public record DemandLogView(
        Long id,
        String at,
        String action,
        String actionText,
        Integer fromStatus,
        Integer toStatus,
        Long operatorUserId,
        String operatorName,
        Boolean adminOverride,
        String note) {
}