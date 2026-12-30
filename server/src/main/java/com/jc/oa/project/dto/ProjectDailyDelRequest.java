package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.List;

/**
 * POST /api/project/daily-del 请求体: 按天物理删 (多选删除, dates = 日报页签行键 date 集;
 * 值域闸在 {@link com.jc.oa.project.service.ProjectDailyDelValidator}, 幂等空过)。
 */
public record ProjectDailyDelRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        List<String> dates) {
}
