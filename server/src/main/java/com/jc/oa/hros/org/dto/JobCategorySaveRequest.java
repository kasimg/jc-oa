package com.jc.oa.hros.org.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/org/job-category/save 请求体 (原站 job_title_group/add 批量制, §7.3):
 * 单发也要包一层 groups 数组, 响应回 ids[]。每行 {title, supJobTitleGroupId},
 * title 必填, sup 可空 = 根节点 (传了须存在, 写服务校验)。
 *
 * <p>2026-11-15 契约补全: 原 DTO 只收 title/sup, 而前端表单有 id(编辑)/code/description/sort
 * 四字段 —— 前端发出去全被丢弃, 编辑也退化成新增。四字段补为可选入参:
 * id 非空 = 折叠到该行 (编辑); code 空串 = 不占编码唯一; 其余空 = 保持库内现值。</p>
 */
public record JobCategorySaveRequest(
        @NotEmpty(message = "至少提供一个岗位类别") List<@Valid Group> groups) {

    /** 单行入参 (原站 add 必填仅 title; id 非空 = 编辑该行, 空 = 新增)。 */
    public record Group(
            @NotBlank(message = "类别名称为必填") @Size(max = 100, message = "类别名称过长")
            String title,
            String supJobTitleGroupId,
            /** 编辑目标行 id; 空 = 新增 */
            String id,
            @Size(max = 30, message = "类别编码过长") String code,
            @Size(max = 500, message = "类别描述过长") String description,
            Integer sort) {
    }
}
