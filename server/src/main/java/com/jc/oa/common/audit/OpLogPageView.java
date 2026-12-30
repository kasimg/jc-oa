package com.jc.oa.common.audit;

import java.util.List;

/** 审计分页出参形状单源 (轮6 ③); params 为 JSONB 原文串, 前端自解析 */
public record OpLogPageView(long total, List<Row> rows) {

    public record Row(long id, String at, Long userId, String userName, String method,
            String uri, String params, boolean ok, String errCode, int costMs,
            String traceId, String ip) {
    }
}
