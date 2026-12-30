package com.jc.oa.settle.dto;

/** 结算单 payNoteLogs 条目出参 ({at,who,from,to} 同款形状, 与写入侧逐键一致)。 */
public record SettlePayNoteLogView(String at, String who, String from, String to) {
}
