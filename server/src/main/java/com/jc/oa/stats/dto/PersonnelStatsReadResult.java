package com.jc.oa.stats.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.stats.DashboardConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/dashboard/personnel-stats 响应壳 (rows = {@link View} 单对象; 端点壳约定 {rows, hiddenColumns})。
 * 人事仪表盘基础统计: 部门人数分布 + 在职状态分布 + 用工性质分布 + 近 N 月入离职趋势。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {DashboardConstants.KEY_PERSONNEL_STATS})
public record PersonnelStatsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {

    /**
     * 仪表盘统计视图 (行键 camelCase; Long 键经全局 Jackson 序列化为字符串, 前端收 Number)。
     *
     * @param deptDistribution 部门在职人数分布 (按人数降序; 无在职成员的部门不出行)
     * @param statusDistribution 在职状态分布 (work_status 统计五档, 剔除放弃入职 -2, 0 也出行)
     * @param workTypeDistribution 在职用工性质分布 (work_type 五档全量, 0 也出行)
     * @param hireLeaveTrend 近 N 自然月入职/离职趋势 (含当月, 月键升序; N 缺省 6)
     */
    public record View(
            List<DeptItem> deptDistribution,
            List<StatusItem> statusDistribution,
            List<WorkTypeItem> workTypeDistribution,
            List<TrendItem> hireLeaveTrend) {
    }

    /** 部门分布档 (departmentId 空串 = 未挂部门; 部门名缺失折空串)。 */
    public record DeptItem(String departmentId, String departmentName, long count) {
    }

    /** 状态分布档 (码 + 文案 + 人数; 0 也出行, tab 计数口径)。 */
    public record StatusItem(int workStatus, String workStatusText, long count) {
    }

    /** 用工性质分布档 (0 全职/1 实习/2 兼职/3 劳务/4 其他; 0 也出行)。 */
    public record WorkTypeItem(int workType, String workTypeText, long count) {
    }

    /** 趋势月桶 (month = yyyy-MM; hireCount 入职、leaveCount 已确认离职)。 */
    public record TrendItem(String month, long hireCount, long leaveCount) {
    }
}
