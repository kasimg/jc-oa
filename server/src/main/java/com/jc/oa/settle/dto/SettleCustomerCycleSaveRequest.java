package com.jc.oa.settle.dto;

/**
 * POST /api/settle/customer-cycle-save 请求体: 设置项目默认结算周期 (仅影响该项目未录月份预览与后续录入)。
 * type = monthly / custom / manual; custom 须带 startDay/endDay (1~31, 结束日小于起始日表示跨月,
 * 缺省上月 21 日至本月 20 日)。
 */
public record SettleCustomerCycleSaveRequest(String project, String type, Integer startDay, Integer endDay) {
}
