package com.jc.oa.settle.dto;

/** 审批通过 (契约 §2 /pass, passApply): id* who? —— who 是业务字段 (A4 例外):
 */
public record SettlePassRequest(String id, String who) {
}
