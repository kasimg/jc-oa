package com.jc.oa.hros.org.dto;

/**
 * 职级树叶子视图 (行对应原站 job_level/tree 的职级行: name/grade/group + selectName 下拉名)。
 */
public record JobLevelNodeView(
        Long id,
        String name,
        Integer grade,
        Long groupId,
        String groupName,
        Integer sort,
        String selectName) {
}
