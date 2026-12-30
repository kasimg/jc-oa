package com.jc.oa.supplier.service;

/**
 * 字段级 diff 一行 (契约 §1 ChangeField / sup_change_req.fields JSONB 元素):
 * k=前端键 (type/licenseExp/accounts.bank/…), label=中文 label, from/to=展示串
 * (空档 "—"、空附件组 "无"、联系人逐字段行 (phone 对位)、布尔 "true"/"false")。
 */
public record SupplierField(String k, String label, String from, String to) {
}
