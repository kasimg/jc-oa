package com.jc.oa.fin.dto;

/** 公司账户留痕单条出参 ({at,who,field,from,to}; detail 非 JSON 时 field=原文兜底)。 */
public record FinCoAcctLogView(String at, String who, String field, String from, String to) {
}
