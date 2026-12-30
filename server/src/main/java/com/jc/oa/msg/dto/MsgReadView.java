package com.jc.oa.msg.dto;

/** 已读置态出参 ({updated: 本次置态行数}, 单条/全部已读共用)。 */
public record MsgReadView(int updated) {
}
