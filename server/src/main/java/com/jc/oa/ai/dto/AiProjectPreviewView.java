package com.jc.oa.ai.dto;

import java.util.List;

/**
 * AI 项目预检汇总壳: 五项计数 + 原序逐项结果。
 */
public record AiProjectPreviewView(int total, int ready, int skipped, int needsInput, int failed,
        List<AiProjectItemView> items) {
}
