package com.jc.oa.flow.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 审批时间线一格 (契约 §1 steps[]); skip 是引擎自走格专属键, 仅 true 时出现。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FlowStepView(String node, boolean ok, String who, String acct, String role,
        String at, String note, Boolean skip) {
}
