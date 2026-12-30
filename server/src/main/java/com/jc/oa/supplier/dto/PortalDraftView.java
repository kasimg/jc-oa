package com.jc.oa.supplier.dto;

/**
 * 门户草稿读口响应 (GET /api/portal/draft, 2026-11-07 待拍板清账 B6b): 换设备也能找回草稿。
 * id = 会话 sid 反查的本档编号 S-00xx (非供应商会话 null, 档案不收前端传入); draft = draft_payload
 * 原样快照 (形状 = /change-submit 请求体, 与 /draft-save 写入同形; 无草稿 null)。
 * 草稿不进 SupplierRowView (脱敏 golden 钉行形状), 单独出口。
 */
public record PortalDraftView(String id, SupplierProfileRequest draft) {
}
