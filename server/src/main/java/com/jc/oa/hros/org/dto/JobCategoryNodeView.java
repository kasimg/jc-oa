package com.jc.oa.hros.org.dto;

import java.util.List;

/**
 * 岗位类别树节点视图 (GET /api/org/job-categories 行形态; 原站 job_title_group/tree 节点)。
 * level 根起算 (根 = 1), sortText 按 id 现算 ("9999"+8 位, 原站建档自增形态);
 * desc 是原站键名, 与旧 web 契约 description 同源 (可空, null 折空串);
 * positionCount = 该类别直属未删岗位数。
 */
public record JobCategoryNodeView(
        Long id,
        Long parentId,
        String name,
        String code,
        String description,
        String desc,
        Integer sort,
        String sortText,
        int level,
        int positionCount,
        List<JobCategoryNodeView> children) {
}
