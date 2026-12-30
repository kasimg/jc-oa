package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 按单号集的批量动作 (V160 结算批次化): draft-submit-batch / withdraw-batch / draft-delete
 * 三端点共用; 同事务全或无 (任一单不满足前置 → 整批拒), ids = 结算申请单号集 (SA-...)。
 */
public record SettleIdsRequest(List<String> ids) {
}
