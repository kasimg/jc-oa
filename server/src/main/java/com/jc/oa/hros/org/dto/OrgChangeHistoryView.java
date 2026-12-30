package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.jc.oa.common.config.MillisSerializer;

/**
 * 部门变更留痕行视图 (GET /api/org/department/history)。
 * 键形对齐 §7.1 history/list 实测样本: content 中文一句 + add_dt 毫秒时间戳;
 * addDt 是唯一需要覆盖全局 Long→字符串 序列化的字段 (毫秒值在 JS 安全整数内, 照原站出数字)。
 */
public record OrgChangeHistoryView(
        String content,
        String link,
        String linkText,
        String remark,
        @JsonSerialize(using = MillisSerializer.class) Long addDt) {
}
