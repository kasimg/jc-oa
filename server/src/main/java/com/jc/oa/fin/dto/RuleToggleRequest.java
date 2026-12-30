package com.jc.oa.fin.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/bank/rule-toggle 请求体 —— 前端「启用/停用」按钮就地翻转, 无第二参数。
 *
 * @param id 前端行编号 PR-01 形态
 */
public record RuleToggleRequest(
        @NotBlank(message = "缺少解析规则编号") String id) {
}
