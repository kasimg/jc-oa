package com.jc.oa.accounting.dto;

/**
 * 录入项目全期原始预估请求: kind=revenue/expense; amount 或 unknown=true 二选一; basis 业务依据。
 * 每个项目每类只允许录入一次, 后续只能调整剩余预估。
 */
public record ForecastOriginalRequest(String project, String kind, String amount, Boolean unknown,
        String basis) {
}
