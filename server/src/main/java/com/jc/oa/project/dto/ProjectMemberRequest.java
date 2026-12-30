package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/project/member-add 请求体: members JSONB 追加姓名, logs「添加成员」。
 */
public record ProjectMemberRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        @NotBlank(message = "成员姓名为必填") String name) {
}
