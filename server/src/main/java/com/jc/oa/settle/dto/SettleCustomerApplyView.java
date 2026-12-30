package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 客户结算执行侧申请批 (同项目同结算月份非草稿申请, 多条批取单号最大行所在批):
 * key = 批键; state = 批内一致状态词 (不一致出 ""); supplierCount = 批内去重供应商数;
 * rows = 批内单号升序完整申请行 (含已回退/已结算)。
 */
public record SettleCustomerApplyView(String key, String state, Integer supplierCount,
        List<SettleApplyView> rows) {
}
