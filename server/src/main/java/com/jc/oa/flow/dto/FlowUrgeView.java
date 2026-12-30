package com.jc.oa.flow.dto;

/**
 * 催办留痕一格 (已催 N 次, urges[] 只 at/by 两键)。
 */
public record FlowUrgeView(String at, String by) {
}
