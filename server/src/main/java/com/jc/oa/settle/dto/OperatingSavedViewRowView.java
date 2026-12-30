package com.jc.oa.settle.dto;

import java.util.Map;

/** 个人常用视图行: 名称 + 筛选条件 (键值均为字符串, 与看板查询串同源) */
public record OperatingSavedViewRowView(String id, String name, Map<String, String> filters,
        String updatedAt) {
}
