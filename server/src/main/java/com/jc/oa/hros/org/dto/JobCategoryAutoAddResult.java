package com.jc.oa.hros.org.dto;

import java.util.List;

/**
 * POST /api/org/job-category/auto-add 回执 (原站 partial 语义):
 * success = 已建类别 id (先父后子, 深度优先); error = 失败节点 {title, errmsg},
 * 失败节点不阻断其它分支 (原站同一响应形状)。
 */
public record JobCategoryAutoAddResult(List<Long> success, List<AutoAddError> error) {

    /** 失败节点 (title 为模板原值, 缺失即 null; errmsg 为中文校验句)。 */
    public record AutoAddError(String title, String errmsg) {
    }
}
