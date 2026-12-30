package com.jc.oa.project.dto;

/** 日报留痕单条出参 ({at,action,detail,operator})。 */
public record ProjectDailyLogView(String at, String action, String detail, String operator) {
}
