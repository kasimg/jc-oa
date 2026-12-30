package com.jc.oa.settle.dto;

/** 审批通过 (契约 §2 /pass, passApply): id* who? note? —— who 是业务字段 (A4 例外), note 为可选通过意见 */
public record SettlePassRequest(String id, String who, String note) {

    public SettlePassRequest(String id, String who) {
        this(id, who, null);
    }
}
