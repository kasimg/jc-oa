package com.jc.oa.reim.dto;

/** 报销留痕单条出参 ({at,who,acct,what}, 正序; acct 缺 created_by/账号已删归 "" 前端显「—」)。 */
public record ReimLogView(String at, String who, String acct, String what) {
}
