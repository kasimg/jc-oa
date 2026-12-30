package com.jc.oa.demand.dto;

/** 需求留言单条出参 ({at, user, content}; 按 id 正序, 无编辑/删除)。 */
public record DemandCommentView(Long id, String at, Long userId, String userName, String content) {
}