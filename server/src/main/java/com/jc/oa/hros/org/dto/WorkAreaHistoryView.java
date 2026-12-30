package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.jc.oa.common.config.MillisSerializer;

/**
 * 工作区域变更留痕行视图 (GET /api/org/work-area/history)。
 * 行形对齐 §7.4/§7.7 history: content 中文一句 + action_name/action_by_id + action_dt 毫秒。
 */
public record WorkAreaHistoryView(
        Long id,
        String content,
        String actionName,
        Long actionById,
        String actionType,
        @JsonSerialize(using = MillisSerializer.class) Long actionDt) {
}
