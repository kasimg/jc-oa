package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * POST /api/org/job-category/auto-add 请求体 (原站 job_title_group/auto_add, §7.3):
 * template 由前端内置模板直传, children 可任意层级嵌套 (沙箱递归建树)。
 */
public record JobCategoryAutoAddRequest(
        @NotEmpty(message = "模板不能为空") List<TemplateNode> template) {

    /** 模板节点 (title 逐节点校验, 失败进 error 而不炸整单 —— partial 语义)。 */
    public record TemplateNode(String title, List<TemplateNode> children) {
    }
}
