package com.jc.oa.hros.personnel.dto;

/** 人员状态统计行 (work_status 统计五档, 剔除放弃入职; 计数 0 也出行 —— 统计分析页直接渲染)。 */
public record EmployeeStatusCountView(
        Integer workStatus,
        String workStatusText,
        long count) {
}
