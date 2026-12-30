package com.jc.oa.hros.org.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * POST /api/org/job-position/set-sort 请求体 (原站 job_position/set_sort)。
 * 原站 sort_list 载荷形状未凑齐 (§7.12), 沙箱裁量为 [{id,sort}] 明序数组。
 */
public record JobPositionSortRequest(
        @NotEmpty(message = "排序列表为必填") @Valid List<JobPositionSortInput> sortList) {
}
