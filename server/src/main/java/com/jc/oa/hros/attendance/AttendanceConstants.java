package com.jc.oa.hros.attendance;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Set;
/** 考勤域常量 (读键 / 写权限点 / 值域闸值), 收编散落字面量 (红线 C21)。读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。 */
public final class AttendanceConstants {
    // ==== 读键 (GET /api/attendance/* 响应壳 @PolicyKey 引用) ====
    public static final String KEY_GROUPS = "attendanceGroups";
    public static final String KEY_GROUP = "attendanceGroup";
    public static final String KEY_PUNCHES = "attendancePunches";
    public static final String KEY_DAILIES = "attendanceDailies";
    public static final String KEY_DAILY = "attendanceDaily";
    /** 门户自助总览读键 (GET /api/attendance/self, 行恒「自己」, 身份由会话反查) */
    public static final String KEY_SELF = "attendanceSelf";
    /** 月报表分页读键 (GET /api/attendance/monthlies) */
    public static final String KEY_MONTHLIES = "attendanceMonthlies";
    /** 单人月明细读键 (GET /api/attendance/monthly) */
    public static final String KEY_MONTHLY = "attendanceMonthly";
    /** 假期余额读键 (GET /api/attendance/leave-balances, 授予落表 + 已用派生, 分页不做〔自研定案: 演示量级全量行) */
    public static final String KEY_LEAVE_BALANCES = "attendanceLeaveBalances";
    /** 门户自助我的月报读键 (GET /api/attendance/self/monthly, 复用 self 身份反查, 行恒「自己」) */
    public static final String KEY_SELF_MONTHLY = "attendanceSelfMonthly";
    /** 门户自助我的余额读键 (GET /api/attendance/self/leave-balance, 按会话员工过滤) */
    public static final String KEY_SELF_LEAVE_BALANCE = "attendanceSelfLeaveBalance";
    /** 门户自助月打卡日历读键 (GET /api/attendance/self/calendar, 行恒自己, 与 self/monthly 同源) */
    public static final String KEY_SELF_CALENDAR = "attendanceSelfCalendar";
    /** 门户自助请假时长试算读键 (GET /api/attendance/self/leave-estimate, 刀B B4; 会话员工精算) */
    public static final String KEY_SELF_LEAVE_ESTIMATE = "attendanceSelfLeaveEstimate";
    /** 全局月度确认状态读键 (GET /api/attendance/monthly/confirms, 某月各员工确认状态; 确认率聚合后置〔自研定案〕) */
    public static final String KEY_MONTHLY_CONFIRMS = "attendanceMonthlyConfirms";
    /** 班次库读键 (GET /api/attendance/shifts, V144 刀1) */
    public static final String KEY_SHIFTS = "attendanceShifts";
    /** 全局节假日读键 (GET /api/attendance/holidays?year=, V144 刀1) */
    public static final String KEY_HOLIDAYS = "attendanceHolidays";
    /** 打卡地点读键 (GET /api/attendance/card-points, V144 刀1) */
    public static final String KEY_CARD_POINTS = "attendanceCardPoints";
    /** 打卡 WiFi 读键 (GET /api/attendance/card-wifis, V144 刀1) */
    public static final String KEY_CARD_WIFIS = "attendanceCardWifis";
    /** 候选读键 ×4 (GET /api/attendance/{groups,shifts,card-points,card-wifis}/options, 数据源单源刀) */
    public static final String KEY_GROUP_OPTIONS = "attendanceGroupOptions";
    public static final String KEY_SHIFT_OPTIONS = "attendanceShiftOptions";
    public static final String KEY_CARD_POINT_OPTIONS = "attendanceCardPointOptions";
    public static final String KEY_CARD_WIFI_OPTIONS = "attendanceCardWifiOptions";
    /** 组级特殊日期读键 (GET /api/attendance/group/special-days?groupId=, V144 刀1) */
    public static final String KEY_SPECIAL_DAYS = "attendanceSpecialDays";
    /** 假种字典读键 (GET /api/attendance/leave-types, V146) */
    public static final String KEY_LEAVE_TYPES = "attendanceLeaveTypes";
    /** 假期方案读键 (GET /api/attendance/leave-schemas, V146) */
    public static final String KEY_LEAVE_SCHEMAS = "attendanceLeaveSchemas";
    /** 余额流水读键 (GET /api/attendance/leave-balance-logs, V146) */
    public static final String KEY_LEAVE_BALANCE_LOGS = "attendanceLeaveBalanceLogs";
    /** 排班表读键 (GET /api/attendance/schedules, V148 刀4) */
    public static final String KEY_SCHEDULES = "attendanceSchedules";
    /** 排班请假覆盖读键 (GET /api/attendance/schedule-leaves, V149: 已批假单×区间, 网格假种显示) */
    public static final String KEY_SCHEDULE_LEAVES = "attendanceScheduleLeaves";
    /** 周期计划读键 (GET /api/attendance/schedule-plans, V148 刀4) */
    public static final String KEY_SCHEDULE_PLANS = "attendanceSchedulePlans";

    // ==== 写权限点 (@RequiresPoint 引用; 一期仅 admin 基线持有, PointGate admin 恒通) ====
    public static final String GROUP_EDIT_POINT = "attendance.group.edit";
    public static final String MEMBER_EDIT_POINT = "attendance.member.edit";
    public static final String PUNCH_EDIT_POINT = "attendance.punch.edit";
    public static final String DAILY_RECALC_POINT = "attendance.daily.recalc";
    /** 门户自助打卡点: 2026-11-14 起关停 (V263 撤 approval_staff 双轨授权), 端点与常量保留, 非 admin 无点即 403 */
    public static final String SELF_PUNCH_POINT = "attendance.punch.self";
    /** 月汇总重算点 (单人/组维度共用; 一期仅 admin 基线) */
    public static final String MONTHLY_RECALC_POINT = "attendance.monthly.recalc";
    /** 假期余额授予额度维护点 (save/delete 共用; 一期仅 admin 基线) */
    public static final String BALANCE_EDIT_POINT = "attendance.balance.edit";
    /** 月度考勤确认点 (管理端确认某人某月; 一期仅 admin 基线) */
    public static final String MONTHLY_CONFIRM_POINT = "attendance.monthly.confirm";
    /** 月度考勤取消确认点 (仅管理端〔自研定案: 员工只确认可取消权归管理端〕; 一期仅 admin 基线) */
    public static final String MONTHLY_CANCEL_POINT = "attendance.monthly.cancel";
    /** 月度确认通知动作值域 (V149 /monthly/notify 请求 action, DTO 契约 javadoc: 1 发送全员确认邀请 2 提醒未确认者) */
    public static final int NOTIFY_ACTION_SEND = 1;
    public static final int NOTIFY_ACTION_REMIND = 2;
    /** 门户自助月确认点 (V117 carrier 授 approval_staff): 员工确认「自己」的月 (身份会话反查禁传 id), 与管理端点互不包含 */
    public static final String SELF_CONFIRM_POINT = "attendance.confirm.self";
    /** 班次库维护点 (save/delete 共用; V144 刀1, 一期仅 admin 基线) */
    public static final String SHIFT_EDIT_POINT = "attendance.shift.edit";
    /** 全局节假日维护点 (save/delete 共用; V144 刀1, 一期仅 admin 基线) */
    public static final String HOLIDAY_EDIT_POINT = "attendance.holiday.edit";
    /** 打卡地点维护点 (save/delete 共用; V144 刀1, 一期仅 admin 基线) */
    public static final String CARD_POINT_EDIT_POINT = "attendance.cardpoint.edit";
    /** 打卡 WiFi 维护点 (save/delete 共用; V144 刀1, 一期仅 admin 基线) */
    public static final String CARD_WIFI_EDIT_POINT = "attendance.cardwifi.edit";
    /** 假期管理维护点 (假种字典/方案/手动调整/清零 共用; V146, 一期仅 admin 基线) */
    public static final String LEAVE_MANAGE_POINT = "attendance.leave.manage";
    /** 排班维护点 (手动排班/清班/周期计划/铺排 共用; V148 刀4, 一期仅 admin 基线) */
    public static final String SCHEDULE_EDIT_POINT = "attendance.schedule.edit";

    // ==== MyBatis @Param 名 (mapper 注解参数位, 照 ApprovalConstants 先收入域常量) ====
    public static final String SYS_USER_ID = "sysUserId";
    public static final String GROUP_ID = "groupId";
    public static final String EMPLOYEE_ID = "employeeId";
    public static final String WORK_DATE = "workDate";
    public static final String MONTH_START = "monthStart";
    public static final String MONTH_END = "monthEnd";
    public static final String YEAR_START = "yearStart";
    public static final String YEAR_END = "yearEnd";
    public static final String FORM_ID = "formId";
    public static final String CANCEL_FORM_ID = "cancelFormId";
    public static final String FORM_IDS = "formIds";
    public static final String LEAVE_TYPE = "leaveType";

    /** 打卡来源值域 (V144 值域放宽, AttendancePunchSourceEnum): 1管理端补录 / 2门户自助 / 3地点 / 4WiFi; 硬件/企微/钉钉复刻排除 */
    public static final int PUNCH_SOURCE_ADMIN = 1;
    public static final int PUNCH_SOURCE_SELF = 2;
    public static final int PUNCH_SOURCE_POINT = 3;
    public static final int PUNCH_SOURCE_WIFI = 4;
    /** 补卡审批回写 (V145; AttendancePunchSourceEnum 未含 —— 仅 DB CHECK 与本常量对齐) */
    public static final int PUNCH_SOURCE_PATCH_CARD = 5;
    /** App 人脸打卡镜像 (V186; AttendancePunchSourceEnum.APP_FACE, checkin 域判定通过同事务落) */
    public static final int PUNCH_SOURCE_APP_FACE = 6;
    /** 模拟打卡 (V218; AttendancePunchSourceEnum.SIMULATED, 打卡模拟页签专用, 真实链路可一键清理, 择期整刀删除) */
    public static final int PUNCH_SOURCE_SIMULATED = 7;
    /** 打卡模拟写权限点 (dry-run/punch/cleanup 三端点共用; 管理面 admin 恒通, 不播种) */
    public static final String SIMULATE_POINT = "attendance.simulate.edit";
    /** 模拟真打/清理日志模板 ({} = 员工·上下卡词面·时刻 / 删卡张数·重算员工数) */
    public static final String LOG_SIM_PUNCH = "模拟打卡: 员工 {} {} 卡 @ {} 落流水 (source=7)";
    public static final String LOG_SIM_CLEANUP = "模拟数据清理: 逻辑删 {} 张 source=7 卡, 重算 {} 名员工区间";
    /** 点名名单分隔符 (摘人待确认闸等错误文案多人拼接) */
    public static final String NAME_SEPARATOR = "、";

    /** 班段值域 (hros_att_punch.stage_no / 班次多段上限, CHECK 兜底) */
    public static final int STAGE_MIN = 1;
    public static final int STAGE_MAX = 3;

    /** 双周工作日周序锚 (V144): 锚取 2026-01-05 (周一), 该周用 workdays 位图, 隔周轮 workdays2 */
    public static final String BIWEEKLY_EPOCH_TEXT = "2026-01-05";

    /** 迟到宽限上限分钟 (DB CHECK 兜底同值) */
    public static final int GRACE_MAX_MINUTES = 120;

    /** 可打卡时段默认值 (企微「04:00 - 次日03:59」形态; DB 列默认同值) */
    public static final String CARD_WINDOW_DEFAULT_START = "04:00";
    public static final String CARD_WINDOW_DEFAULT_END = "03:59";

    /** 归属日凌晨界 (G4 企微口径): 此刻之前的下班卡归前一天 (次日 04:00 前下班卡算前一日) */
    public static final String ATTRIBUTION_DAY_BOUNDARY = "04:00";
    /** 归属日凌晨界时刻 (String 常量单源派生, 免二次字面量) */
    public static final LocalTime ATTRIBUTION_BOUNDARY_TIME = LocalTime.parse(ATTRIBUTION_DAY_BOUNDARY);

    /** 打卡地点有效范围上限米 (下限 1 由 DB CHECK 兜底) */
    public static final int CARD_RANGE_MAX_M = 10000;
    /** 打卡地点范围非法文案模板 (String.format 单源) */
    public static final String CARD_RANGE_TEXT = "有效范围须为 1~%d 米";
    /** 节假日年份读侧降级日志模板 (单源) */
    public static final String LOG_HOLIDAY_YEAR_INVALID = "节假日年份筛选非法，折当年: {}";
    /** 班次上下班连写词面分隔符 (段内起止 / 段间) */
    public static final String SPAN_SEP = "~";
    public static final String SPAN_SPACE = " ";

    /** 工作日位图 (bit0=周一 .. bit6=周日): 下限至少一天, 上限七天全周 */
    public static final int WORKDAY_BITMAP_MIN = 1;
    public static final int WORKDAY_BITMAP_MAX = 127;

    /** 周内序号值域 (写侧 workdays 列表元素 1~7) */
    public static final int WEEKDAY_MIN = 1;
    public static final int WEEKDAY_MAX = 7;

    /** 日结重算区间上限 (天) —— 同步重算不做异步任务, 上限兜住请求耗时 (沙箱演示口径) */
    public static final int RECALC_MAX_DAYS = 92;

    /** 离职员工状态 (work_status=4, hros_employee; 组圈定与日结展开剔除) */
    public static final int EMPLOYEE_STATUS_LEFT = 4;

    /** 在职值域 (work_status 1试用/2正式/3待离职, 对齐花名册 ROSTER_ALL_SQL 与组织删部门闸口径; 挂组/设班闸与铺排展开共用 —— -1 未填写/待入职与 4 已离职都算非在职) */
    public static final int EMPLOYEE_ON_DUTY_MIN = 1;
    public static final int EMPLOYEE_ON_DUTY_MAX = 3;

    /** 年度值域闸 (写侧严闸 ATT-1035; 月报表/假期余额共用, 沙箱演示口径不做远期档案) */
    public static final int YEAR_MIN = 1970;
    public static final int YEAR_MAX = 2100;

    /** 月份值域闸 (写侧严闸 ATT-1036) */
    public static final int MONTH_MIN = 1;
    public static final int MONTH_MAX = 12;

    /** 自助月历 month 参数格式闸 (YYYY-MM 月段 01~12; 空=本月走 OaTime.today; 非法 ATT-1116) */
    public static final String RE_SELF_MONTH = "^\\d{4}-(0[1-9]|1[0-2])$";
    /** 授予天数上限 (整天粒度, 一年至多 366 天; ATT-1039) */
    public static final int BALANCE_GRANTED_MAX = 366;

    /** 请假半日档码值 (V117 只读消费 approval start_slot/end_slot, 对齐 ApprovalLeaveSlotEnum: 1=上午/2=下午; 不 import approval 枚举避免域耦合) */
    public static final int LEAVE_SLOT_AM = 1;
    public static final int LEAVE_SLOT_PM = 2;

    /** 日结请假冲抵粒度标记 (hros_att_daily.leave_portion: 1=整天/2=半天〔自研定案, V117〕/3=小时假 V300) */
    public static final int DAILY_PORTION_FULL = 1;
    public static final int DAILY_PORTION_HALF = 2;
    public static final int DAILY_PORTION_HOUR = 3;

    /** 日结请假免卡段 (V222 G3, hros_att_daily.leave_free_slot; 单源 AttendanceLeaveUtils.freeOf): 1=无假 2=整天免卡 (整天假与中间日, 状态恒请假) */
    public static final int LEAVE_FREE_NONE = 1;
    public static final int LEAVE_FREE_FULL = 2;
    /** 3=免上午 (结束日上午止, 下午须打上下班卡, 迟到锚=午休止); 4=免下午 (起始日下午起, 上午须打上下班卡, 离岗不判早退) */
    public static final int LEAVE_FREE_AM = 3;
    public static final int LEAVE_FREE_PM = 4;
    /** 5=小时假免卡时段 (V300: 档空 + ext.hours + 时刻齐 → 窗口免卡, 窗外按卡判锚平移; 单源 AttendanceLeaveUtils.freeOf) */
    public static final int LEAVE_FREE_TIME = 5;

    /** 组级特殊日期类型码值 (V144: 1=无需打卡/2=需打卡; AttendanceSpecialDayTypeEnum 对齐) */
    public static final int SPECIAL_DAY_OFF = 1;
    public static final int SPECIAL_DAY_WORK = 2;

    /** 全局节假日类型码值 (V144: 1=休/2=班; AttendanceHolidayTypeEnum 对齐) */
    public static final int HOLIDAY_OFF = 1;
    public static final int HOLIDAY_WORK = 2;

    // ==== V146 假期管理树码值 ====
    /** 假种码值域 (V146 对齐原站 14 种; ATT-1038 文案同步) */
    public static final int LEAVE_TYPE_MIN = 1;
    public static final int LEAVE_TYPE_MAX = 14;
    /** 允许删除的假种码位 (2026-12-23 拍板: 9路途/10探亲/11看护/12非出勤/14哺乳; 其余码位不可删) */
    public static final Set<Integer> LEAVE_TYPE_DELETABLE_CODES = Set.of(9, 10, 11, 12, 14);
    /** 假种单位 (hros_leave_type.unit): 1天/2小时 */
    public static final int LEAVE_UNIT_DAY = 1;
    public static final int LEAVE_UNIT_HOUR = 2;
    /** 假期方案有效期模式 (hros_leave_schema.expiry_mode): 1自然年/2入职日顺延 */
    public static final int EXPIRY_NATURAL_YEAR = 1;
    public static final int EXPIRY_HIRE_ANNIVERSARY = 2;
    /** 排班来源词面 (V148) */
    public static final String TEXT_SOURCE_MANUAL = "手动排班";
    public static final String TEXT_SOURCE_PLAN = "周期铺排";
    public static final String TEXT_SOURCE_EXCHANGE = "调换班";
    /** 周序列休位占位 (JSON 序列中 null 休的字符串形态) */
    public static final String SEQ_REST_PLACEHOLDER = "0";
    /** 排班日期区间非法文案 (String.format 单源) */
    public static final String TEXT_SCHEDULE_RANGE = "%s ~ %s";

    /** 排班来源 (hros_att_schedule.source): 1手动/2周期铺排/3调换班/4自助/5导入 */
    public static final int SCHEDULE_SOURCE_MANUAL = 1;
    public static final int SCHEDULE_SOURCE_PLAN = 2;
    public static final int SCHEDULE_SOURCE_EXCHANGE = 3;

    /** 余额变动类型 (hros_leave_balance_log.change_type) */
    public static final int BALANCE_GRANT = 1;
    public static final int BALANCE_DEDUCT = 2;
    public static final int BALANCE_ADJUST = 3;
    public static final int BALANCE_CLEAR = 4;
    public static final int BALANCE_OVERTIME_IN = 5;
    public static final int BALANCE_CANCEL_ROLLBACK = 6;
    /** 8=授予覆写留痕 (F-D8: save/delete 口审计; days 恒 0 不参与派生, 只记 granted 覆写前后) */
    public static final int BALANCE_SAVE_MARK = 8;
    /** 授予覆写留痕备注模板 (String.format 单源, F-D8; %s=天数文本) */
    public static final String TEXT_BALANCE_SAVE_ADD = "授予额度新增: %s 天";
    public static final String TEXT_BALANCE_SAVE_OVERWRITE = "授予额度覆写: %s→%s 天";
    public static final String TEXT_BALANCE_SAVE_DELETE = "授予额度删除: 原 %s 天";
    /** 留痕备注与经办人备注的拼装模板 (动作说明在前, 经办人补充在后) */
    public static final String TEXT_BALANCE_SAVE_JOIN = "%s；%s";
    /** 小时→天折算基准 (无班次工时兜底, 与 ApprovalDurationUtils 同值口径) */
    public static final BigDecimal HOURS_PER_DAY = BigDecimal.valueOf(8);
    /** 年资档 JSON 键 (方案配置) */
    public static final String TIER_KEY_MIN_YEARS = "minYears";
    public static final String TIER_KEY_DAYS = "days";
    /** 销假 ext JSON 键 (原单号) */
    public static final String CANCEL_KEY_ORIGIN_FORM_ID = "originFormId";
    /** 调换班 ext JSON 键 (V148): 换班日/目标班次 */
    public static final String EXCHANGE_KEY_WORK_DATE = "workDate";
    public static final String EXCHANGE_KEY_TARGET_SHIFT_ID = "targetShiftId";
    /** 月报导出词表 (表头/年月格式/文件名与 url 模板/CSV 词) 见 {@link AttendanceExportTexts} */

    /** 余额组合键分隔符 (内部 Map 键, 非业务词面) */
    public static final String BALANCE_KEY_SEP = ":";
    /** 变动类型词面 (V146) */
    public static final String TEXT_CHANGE_GRANT = "发放";
    public static final String TEXT_CHANGE_DEDUCT = "扣减";
    public static final String TEXT_CHANGE_ADJUST = "调整";
    public static final String TEXT_CHANGE_CLEAR = "清零";
    public static final String TEXT_CHANGE_OVERTIME = "加班转入";
    public static final String TEXT_CHANGE_ROLLBACK = "销假回滚";
    public static final String TEXT_EXPIRY_NATURAL = "自然年";
    public static final String TEXT_EXPIRY_ANNIVERSARY = "入职日顺延";
    /** 回写备注与日志模板 */
    public static final String REMARK_OVERTIME_TRANSFER = "加班审批折算";
    public static final String REMARK_CANCEL_ROLLBACK = "销假审批回滚";
    public static final String TEXT_BALANCE_ALREADY_ZERO = "余额已为零，无需清零";

    // ==== V145 补卡回写日志模板 ====
    public static final String LOG_PATCH_CARD_DUP = "补卡回写: 员工 {} 时刻 {} 已有打卡, 幂等跳过";
    public static final String LOG_PATCH_CARD_INSERTED = "补卡回写: 员工 {} 补 {} 卡落流水 (组快照 {})";
    public static final String LOG_PATCH_CARD_NAME_MISSING = "补卡回写: 员工 {} 维表行缺失, 人名列未拼";
    public static final String LOG_APP_FACE_DUP = "App人脸镜像: 员工 {} 时刻 {} 已有打卡, 幂等跳过";
    public static final String LOG_APP_FACE_MIRRORED = "App人脸镜像: 员工 {} {} 卡落流水 (组快照 {})";

    /** 月度考勤确认状态 (hros_att_monthly.confirm_status: 0=未确认/1=已确认) */
    public static final int CONFIRM_UNCONFIRMED = 0;
    public static final int CONFIRM_CONFIRMED = 1;

    // ==== 手动调整 (年假自动配给常量见 AttendanceAutoGrantConstants, 2026-11-05 分家) ====
    /** 手动调整请求动作 3=设为指定值 (仅请求动作位, change_type 仍落发放/扣减); mapper @Param 名 */
    public static final int BALANCE_ACTION_SET = 3;
    public static final String STAT_YEAR = "statYear";
    public static final String TEXT_BALANCE_SET_NO_DIFF = "设值与当前余额一致，无变化";

    private AttendanceConstants() {
    }
}
