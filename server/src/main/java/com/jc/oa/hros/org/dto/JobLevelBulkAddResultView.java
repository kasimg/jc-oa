package com.jc.oa.hros.org.dto;

import java.util.List;

/** 按职等批量建级结果 (createdCount = 本次实际新建条数; 已占用职等跳过, 重复点击幂等)。 */
public record JobLevelBulkAddResultView(
        int createdCount,
        List<JobLevelView> levels) {
}
