package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * 数据范围勾选树节点 (原站 219-scope_info 样本键形):
 * {sort, sup_department_id, name, level, is_select, id, list[]}; 根节点 level=1,
 * 根 sup_department_id = null (样本显式带 null, 故本类不做 NON_NULL 省略)。
 * is_select 为逐节点布尔: 祖先勾选不自动下钻 (由 select_all 或明细表命中决定)。
 */
public record OrgScopeNodeView(
        String id,
        @JsonProperty("sup_department_id") String supDepartmentId,
        String name,
        Integer level,
        Integer sort,
        @JsonProperty("is_select") Boolean isSelect,
        List<OrgScopeNodeView> list) {
}
