package com.jc.oa.reim.dto;

/**
 * 财务调整报销费用归属月请求 (POST /api/reim/attribution-month):
 * id = 报销单号; attributionMonth = 目标归属月 yyyy-MM。
 */
public record ReimAttributionRequest(String id, String attributionMonth) {
}
