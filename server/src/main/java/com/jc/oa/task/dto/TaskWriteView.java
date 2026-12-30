package com.jc.oa.task.dto;

import java.util.List;

/**
 * 四个写端点的统一回执: 写后受影响行 (下发 = 新建的 N 行; 完成/编辑 = 1 行; 整批撤回 = 该批全部行)。
 * 前端原地覆写列表行, 不用重拉列表。
 */
public record TaskWriteView(List<TaskRowView> rows) {
}
