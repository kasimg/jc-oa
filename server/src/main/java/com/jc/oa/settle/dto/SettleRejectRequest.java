package com.jc.oa.settle.dto;

/** 驳回 (契约 §2 /reject, rejectApply): id* note* who? —— note 必填 (STL-0003)。 */
public record SettleRejectRequest(String id, String note, String who) {
}
