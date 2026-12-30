package com.jc.oa.ar.dto;

/**
 * 录入完成请求 (契约 §2 /finish-entry): id* invoice* due*。仅整理中可执行 (否则 AR-0003)。
 */
public record ArFinishEntryRequest(String id, String invoice, String due) {
}
