package com.jc.oa.settle.dto;

/** 付款备注编辑 (契约 §2 /bill-paynote, 前端 setBillPayNote): id* note ——
 * note 空串=清空 (留痕 to 记「—」); 「—」→「—」即清空又没写新值 = 无改动,
 */
public record SettleBillPayNoteRequest(String id, String note) {
}
