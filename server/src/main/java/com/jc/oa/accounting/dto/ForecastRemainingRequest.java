package com.jc.oa.accounting.dto;

/**
 * 调整项目剩余预估请求: kind=revenue/expense; amount 或 unknown=true 二选一; basis 调整依据必填。
 * 每次调整追加历史, 只覆盖尚未确认部分。
 */
public record ForecastRemainingRequest(String project, String kind, String amount, Boolean unknown,
        String basis) {
}
