package com.jc.oa.settle.dto;

/**
 * /urge-pm 出参: 服务端组装的站内信标题与正文 (preview 与实发同源) + 本次留痕行
 * (preview=true 时不发不留痕, log 为 null)。
 */
public record SettleUrgeResultView(String title, String body, SettleUrgeLogView log) {
}
