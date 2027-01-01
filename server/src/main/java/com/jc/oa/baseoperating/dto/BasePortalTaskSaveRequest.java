package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 基地门户新建任务请求（去班组化：强制绑定唯一项目 + 执行计价明细 + 任务负责人，绩效规则可留空推迟补入）。
 */
public record BasePortalTaskSaveRequest(
        @NotNull(message = "请选择所属基地") Long baseId,
        @NotNull(message = "请选择所属项目") Long projectId,
        @NotNull(message = "请绑定一条执行计价明细") Long pricingDetailId,
        @NotNull(message = "请指定任务负责人") Long ownerUserId,
        String title,
        Long perfRuleId) {
}
