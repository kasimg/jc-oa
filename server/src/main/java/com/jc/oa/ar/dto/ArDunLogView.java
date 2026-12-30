package com.jc.oa.ar.dto;

/** 催收留痕单条出参 ({at,who,way,note}, 正序; way 值域中文)。 */
public record ArDunLogView(String at, String who, String way, String note) {
}
