package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * POST /api/org/position/level-range 请求体 (原站 job_title/update 职级三键, §7.3 seq=181~200)。
 * 原站三键一律要求数组 (传单值报 "value is not a valid list"); 本仓保持数组入参,
 * 元素为职级 id, 按数组顺序落库 (当前岗位三键为单值列, 取首元素, 见写服务注释)。
 */
public record PositionLevelRangeRequest(
        @NotBlank(message = "岗位 id 为必填") String id,
        @NotNull(message = "defaultJobLevelId 必须为数组") List<String> defaultJobLevelId,
        @NotNull(message = "jobLevelTopId 必须为数组") List<String> jobLevelTopId,
        @NotNull(message = "jobLevelFloorId 必须为数组") List<String> jobLevelFloorId) {
}
