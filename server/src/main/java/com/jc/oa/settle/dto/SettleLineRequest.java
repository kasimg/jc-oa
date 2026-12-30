package com.jc.oa.settle.dto;

/**
 * 结算明细行输入 (前端 SettleLine 同形): qty/price/amount/bonus/coef/listPrice 前端是
 * JSON number、十进制字符串或 "" (待定价/未填) —— 用 Object 承接, SettleMapping.num 归一; stage 前端
 * 有值但 schema 无列, 收下落 sys_field_data 载体。coef 缺省 100 (,);
 * listPrice 改前执行价快照可空; 两枚 *Edited 由发起弹窗按差额算好上行 (契约 §2)。
 */
public record SettleLineRequest(String comboId, String type, String unit, String stage, Object qty,
        Object price, Object amount, Object coef, Object listPrice,
        Boolean priceEdited, Boolean amountEdited, Object bonus, String note) {
}
