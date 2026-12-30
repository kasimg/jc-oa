package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.personnel.PersonnelConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/personnel/leave/departure-stats 响应壳 (离职管理五计数卡, 形态照目标站 p20)。
 * 日期维度取待确认离职单的 leave_date, 今日与 30 日内互斥计数。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {PersonnelConstants.KEY_DEPARTURE_STATS})
public record PersonnelDepartureStatsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /** 五计数: 全部待离职 / 超期未离职 / 今日待离职 / 30 日内待离职 / 已离职 */
    public record DepartureStatsView(long pending, long overdue, long dueToday, long within30,
            long left) {
    }
}
