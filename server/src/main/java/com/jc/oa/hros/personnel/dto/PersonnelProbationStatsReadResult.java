package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/personnel/employee/probation-stats 响应壳 (转正管理四计数卡, 形态照目标站 p18)。
 * 今日待转正与 30 日内互斥计数 (今日单列), 无应转正日 (缺入职日/试用月数) 只计入全部。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PersonnelConstants.KEY_PROBATION_STATS})
public record PersonnelProbationStatsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 四计数: 全部待转正 / 超期未转正 / 今日待转正 / 30 日内待转正 */
    public record ProbationStatsView(long total, long overdue, long dueToday, long within30) {
    }
}
