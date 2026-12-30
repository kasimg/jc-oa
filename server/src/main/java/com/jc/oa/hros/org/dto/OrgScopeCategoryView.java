package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * 数据范围单类对象视图 (原站 scope/info 的 dept / work_area 等键)。
 * 有数据 = {objs:[递归节点], select_all:true}; 无数据 = 空对象 {} (照 §7.8 样本):
 * 空类由 {@code objs=空列表 + selectAll=null} + NON_EMPTY 序列化成 {}。
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record OrgScopeCategoryView(
        @JsonProperty("objs") List<OrgScopeNodeView> objs,
        @JsonProperty("select_all") Boolean selectAll) {
}
