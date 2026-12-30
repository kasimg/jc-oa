package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.jc.oa.common.config.MillisSerializer;

/**
 * 职务行视图 (GET /api/org/job-positions, 原站 job_position/simple_list 超集)。
 * sortText 对齐原站 sort_text 定宽补零形态; addDt 为毫秒时间戳 (字段级数字出口)。
 */
public record JobPositionView(
        Long id,
        String name,
        String serialNo,
        String description,
        String competence,
        Integer empCount,
        Integer sort,
        String sortText,
        Long addById,
        @JsonSerialize(using = MillisSerializer.class) Long addDt) {
}
