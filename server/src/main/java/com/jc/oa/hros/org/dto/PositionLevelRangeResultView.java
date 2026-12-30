package com.jc.oa.hros.org.dto;

import java.util.List;

/**
 * 职级范围保存结果: 回显岗位三键 (按实际落库值包成数组, 与入参数组形状对齐) +
 * relatedCount = 该岗位在职员工数 (原站 related_count, 驱动「N 名员工职级可自动变更」提示)。
 */
public record PositionLevelRangeResultView(
        Long id,
        List<Long> defaultJobLevelId,
        List<Long> jobLevelTopId,
        List<Long> jobLevelFloorId,
        long relatedCount) {
}
