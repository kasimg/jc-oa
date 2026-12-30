package com.jc.oa.hros.org.dto;

import java.util.List;

/**
 * 岗位汇报关系视图 (原站 job_title/relation/info 行): 文本快照 + 父岗/子岗引用数组。
 * 结构化关系按边表现算, 文本列在关系变更时同步为「名称逗号相连」的快照,
 * 自由文本模式则保留用户手填文本。
 */
public record PositionRelationView(
        String parentJobTitleText,
        String childrenJobTitleText,
        List<PositionRefView> parentJobTitle,
        List<PositionRefView> childrenJobTitle) {
}
