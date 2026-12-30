package com.jc.oa.kbfile.dto;

/**
 * DELETE /api/kbfile/{id} 响应: data 只带被删行 id 回执 (前端删行免再查)。
 */
public record KbFileDeleteView(Long id) {
}
