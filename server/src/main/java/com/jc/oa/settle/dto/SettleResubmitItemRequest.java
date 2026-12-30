package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 整批重提时单行修改: id = 申请单号, 其余字段形状同 /create (proj/sup 不动, 供应商锁定)。
 */
public record SettleResubmitItemRequest(String id, String month, String payMonth, String payer,
        String way, String note, List<SettleLineRequest> lines) {
}