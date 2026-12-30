package com.jc.oa.customer.dto;

/**
 * 客户对接人行 (bootstrap customers[].contacts 元素 = 写端点 contacts[] 元素, 同一形状)。
 * id 照全局 Long→String 约定出字符串 (项目侧 customer_contacts 存 id 字符串数组, 直接引用)。
 */
public record CustomerContactView(String id, String name) {
}