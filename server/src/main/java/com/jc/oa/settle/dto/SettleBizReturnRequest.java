package com.jc.oa.settle.dto;

import java.util.List;

/** 商务退回预检/批量执行请求: 共用原因 + 可选逐单覆盖原因/状态版本快照 + 沟通确认标志。 */
public record SettleBizReturnRequest(String reason, Boolean communicatedWithSupplier, List<Item> items) {

    /** 单个目标条目 (id = 申请单号或 BT 批次号; expected* 为可选快照, AI 执行强制必填) */
    public record Item(String id, String reason, Integer expectedStatus, Integer expectedVersion) {
    }
}
