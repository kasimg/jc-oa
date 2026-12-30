package com.jc.oa.demand.dto;

/**
 * POST /api/demand/comment 请求体: 当事人留言 (append-only, 无编辑/删除)。
 *
 * <p>内容必填且 ≤1000 (DEMAND-1013), 终态后禁留言 (DEMAND-1010)。</p>
 */
public record DemandCommentRequest(String id, String content) {
}