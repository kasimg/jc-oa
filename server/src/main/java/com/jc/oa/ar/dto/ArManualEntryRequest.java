package com.jc.oa.ar.dto;

import java.math.BigDecimal;

/**
 * AR 手动录入请求 (契约 §2 /manual-entry): customer* proj* amount* invoice due remark?。
 * 校验在 service 手写抛 AR-0005 (jakarta 注解会落 COMMON-0001, 与契约错误码冲突, 不用)。
 */
public record ArManualEntryRequest(String customer, BigDecimal amount, String proj,
        String invoice, String due, String remark) {
}
