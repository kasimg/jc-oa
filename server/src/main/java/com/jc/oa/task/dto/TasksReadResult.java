package com.jc.oa.task.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.task.TaskConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/tasks 响应壳: {rows, hiddenColumns, counts}。
 *
 * <p>ReadGate 的壳构造只回 (rows, hiddenColumns), 统计卡由端点用闭包带进第三格
 * (counts 不是行裁对象, 但整键不发时 (rows == null) 一并置空 —— 供应商基线不该看到任何数字)。
 * hiddenColumns 与聚合 envelope columnAcl 同语义 (无隐藏列 = 空 Map)。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {TaskConstants.READ_KEY})
public record TasksReadResult(Object rows, Map<String, List<String>> hiddenColumns,
        TaskCountsView counts) {
}
