package com.jc.oa.ai.dto;

import java.util.List;

/**
 * AI 项目批量创建汇总壳: 五项计数 + 原序逐项结果。
 */
public record AiProjectBatchView(int total, int created, int skipped, int needsInput, int failed,
        List<AiProjectItemView> items) {
}
