package com.jc.oa.hros.personnel.dto;

/** 人事动态行 (原站 hr_history 裸数组行: 时间串 + 中文句 + ehr 深链)。 */
public record HistoryRowView(
        String addDt,
        String content,
        String empDetailUrl,
        String remark) {
}
