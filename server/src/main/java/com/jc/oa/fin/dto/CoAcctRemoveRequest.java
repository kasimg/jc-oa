package com.jc.oa.fin.dto;

/**
 * POST /api/coacct/remove 请求体 —— 前端删除确认弹窗「删除」钮。
 *
 * @param id 前端行编号 CA1 形态 (尾段数字即 co_account.id); 定位不到 live 行折 COA-0005
 */
public record CoAcctRemoveRequest(String id) {
}
