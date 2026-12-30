package com.jc.oa.stats;

/**
 * stats 报表域·看板常量 (读键 / 聚合口径闸值), 收编散落字面量 (红线 C21)。2026-11-07 数据域清欠期③自
 * hros.dashboard 整包迁入顶层 stats 报表域 (三段式第三段: 法定跨域只读消费域, 跨域读免登记、跨域写即红;
 * 业务域不得反向依赖 stats —— DomainBoundaryTest.nothing_outside_stats_depends_on_stats), 端点 URL 与读键不变。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 * 2026-11-15 工作台退役: 工作台汇总卡端点与其专用常量 (待审单/考勤异常/计薪单聚合口径) 一并删掉,
 * 本域只剩人事仪表盘基础统计一条读面。
 */
public final class DashboardConstants {

    // ==== 读键 (GET /api/dashboard/* 响应壳 @PolicyKey 引用) ====
    /** 人事仪表盘基础统计读键 (部门人数分布 / 在职状态分布 / 近 6 月入离职趋势) */
    public static final String KEY_PERSONNEL_STATS = "dashboardPersonnelStats";

    // ==== 值域口径闸值 (聚合 SQL 消费, 码值单源见各域 enums, 本域只登记聚合口径) ====

    /** 在职状态码下界 (WorkStatusEnum: 试用 1 / 正式 2 / 待离职 3 三档计「在职」;
     *  未填写 -1 未入职、已离职 4 均不计 —— 与薪酬域「在册展开剔除 status=4」互补口径) */
    public static final int WORK_STATUS_ONJOB_MIN = 1;
    /** 在职状态码上界 (含, 同 WORK_STATUS_ONJOB_MIN 注释) */
    public static final int WORK_STATUS_ONJOB_MAX = 3;

    /** 离职单已确认状态 @Param 名 (hros_employee_leave.confirm_status, 取值见 LEAVE_CONFIRMED) */
    public static final String CONFIRM_STATUS = "confirmStatus";
    /** 离职单已确认状态值 (confirm_status=1, 同 PersonnelConstants.LEAVE_CONFIRMED;
     *  趋势「离职」计数只算已确认单, 待确认单不入账) */
    public static final int LEAVE_CONFIRMED = 1;

    /** 趋势月数入参上限 (年度分析取 12; 上限 24 防滥查) */
    public static final int TREND_MONTHS_MAX = 24;

    /** 在职区间下界 @Param 名 */
    public static final String WORK_STATUS_MIN = "workStatusMin";
    /** 在职区间上界 @Param 名 */
    public static final String WORK_STATUS_MAX = "workStatusMax";
    /** 月份起 @Param 名 (趋势窗口) */
    public static final String MONTH_START = "monthStart";
    /** 月份止 @Param 名 */
    public static final String MONTH_END = "monthEnd";

    private DashboardConstants() {
    }
}
