package com.jc.oa.hros.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 流程定义保存请求 (V163; 刀2 变体体系与发起范围双退役): 每型恰一默认行按型 upsert,
 * id/defKind/scopeKind/scopeValues 不再随请求。tree 为前端画布整树 JSON 字符串
 * (形状见 V164 文件头); 发起全员, 树内 initiator 条件只做路由分流。条件维度开关 condDims
 * 已退役 (条件维刀), 树内维度对预设集闸。dedupMode/emptyNodeMode 空折默认码。
 */
public record ApprovalFlowDefSaveRequest(
        @NotNull Integer formType,
        @NotBlank String name,
        @NotBlank String tree,
        Integer dedupMode,
        Integer emptyNodeMode,
        Boolean enabled) {
}
