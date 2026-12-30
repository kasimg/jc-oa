package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 批量发起结算申请 (V160 /create-batch, 结算批次化): items = 现有 /create 请求原样数组,
 * 每条自含供应商/打款公司/付款方式/周期/付款月份/asDraft; 同事务全或无, 批内共一个 BT- 批次号。
 */
public record SettleCreateBatchRequest(List<SettleCreateRequest> items) {
}
