package com.jc.oa.settle.dto;

import java.util.List;
import java.util.Map;

/** 上传材料包解析结果: 写入 JSONB 的当前轮条目 (盖章件 + 发票) */
public record SettleBillUploadResult(List<Map<String, Object>> stampItems,
        List<Map<String, Object>> invItems) {
}
