package com.jc.oa.common.trail.dto;

/**
 * 统一业务时间线查询条件: 按项目、单据 (单号/类型)、单据类型、操作人、时间范围与事件类型筛选。
 */
public record TimelineQuery(String project, String doc, String docType, String operator,
        String from, String to, String event) {

    public static TimelineQuery of(String project, String doc, String docType, String operator,
            String from, String to, String event) {
        return new TimelineQuery(project, doc, docType, operator, from, to, event);
    }
}
