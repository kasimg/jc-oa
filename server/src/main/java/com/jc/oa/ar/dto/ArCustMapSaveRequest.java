package com.jc.oa.ar.dto;

/**
 * 客户名称映射新增/更新请求 (契约 §2 /custmap-add /custmap-update): pdf* cust*;
 * update 侧另有 id* (add 时为 null)。
 */
public record ArCustMapSaveRequest(String id, String pdf, String cust) {
}
