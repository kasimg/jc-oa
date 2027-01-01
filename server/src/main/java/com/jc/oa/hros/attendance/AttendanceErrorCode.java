package com.jc.oa.hros.attendance;

import com.jc.oa.common.web.ErrorCode;
/**
 * 考勤域错误码 (ATT-1xxx) —— 业务失败一律 HTTP 200 + envelope code (照 PER/APR-1xxx 先例)。
 * 与原站差异显式化 (原站考勤组写侧探测确定性 500 bug, 只抓到校验链, 组语义自研裁剪,
 * 详见 attendance.md 回填):
 * ① V144 刀1 起班次库真做 (多段班/休息段/半天切分/可打卡时段/宽限), 组类型 1固定/2排班
 *    真做, 100 弹性/98 不打卡码位预留但引擎按固定班降级 (备案偏离);
 * ② 卡方式做台账式地点/WiFi (source 3/4), 硬件考勤机/企微/钉钉三族仍不做,
 *    不做真实距离/网络判定 (无 GPS/探针, 备案偏离);
 * ③ 换组必须显式先摘 (ATT-1011), 原站选人组件是「后占者赢」口径, 本仓取更保守的显式闸;
 * ④ 同刻重复打卡显式拒 (ATT-1020) 而非静默忽略 —— 幂等吞写请求会造成「打上了」的错觉;
 * ⑤ 日结冲抵认「已批请假单覆盖当日」, V117 起支持半天粒度 (leave_portion 标记列, 月报出小数);
 * ⑥ 月度考勤确认 (V117): V292 起确认不再锁重算 —— 重算命中即回未确认并清确认人/时刻;
 *    封账锁改由「考勤组×月」承载 (hros_att_group_month), ATT-1043/ATT-1084 随行级封账态退役。
 */
public enum AttendanceErrorCode implements ErrorCode {
    /** 考勤组不存在 (含逻辑删 / id 非数字) */
    GROUP_NOT_FOUND("ATT-1001", "考勤组不存在或已删除"),
    /** 组名未删行内唯一 (编辑排除自身) */
    GROUP_NAME_DUPLICATE("ATT-1002", "考勤组名称「{}」已存在"),
    /** 上下班/休息时刻必须 HH:mm (LocalTime ISO 解析闸) */
    TIME_INVALID("ATT-1003", "时间 {} 不是合法的 HH:mm"),
    /** 上班区间起止闸 (V220 企微式区间模型; 止晚于起) */
    TIME_RANGE_INVALID("ATT-1004", "时段 {} 必须晚于同时段上班时刻 {}"),

    /** 午休工作班必配: 成对且落在上班区间内 (V220 起 DB CHECK 兜底) */
    REST_INVALID("ATT-1005", "午休为工作班必填: 须成对填写且不超出上下班时间范围"),

    /** 工作日元素值域 1~7 */
    WORKDAYS_INVALID("ATT-1006", "工作日须为 1~7 (周一~周日) 且至少一天"),

    /** 圈定部门/员工 id 必须为数字串 (写侧入口闸; 读侧筛选才允许非法值折未筛选) */
    SCOPE_ID_INVALID("ATT-1007", "圈定 id {} 不是合法数字"),

    /** 员工不存在 (含逻辑删; 挂组/打卡/日结入口闸) */
    EMPLOYEE_NOT_FOUND("ATT-1010", "员工 {} 不存在或已删除"),

    /** 员工已挂他组 (换组显式先摘, 自研收紧, 见类注释差异③) */
    MEMBER_BOUND_OTHER("ATT-1011", "员工 {} 已归属其他考勤组，请先从原组摘除"),

    /** 摘除动作的对象不在本组 */
    MEMBER_NOT_IN_GROUP("ATT-1012", "员工 {} 不在该考勤组中"),

    /** 有人挂组不可删组 (先清空成员) */
    GROUP_HAS_MEMBERS("ATT-1013", "该考勤组仍有成员，不可删除"),

    /** 同员工同刻重复卡显式拒 (差异④; punched_at 精确到库内微秒等值判定) */
    PUNCH_DUPLICATE("ATT-1020", "该时刻已存在打卡记录，请勿重复补录"),

    /** 卡类型 1上班/2下班 */
    PUNCH_TYPE_INVALID("ATT-1021", "打卡类型须为 1=上班 / 2=下班"),

    /** 补录时刻格式 yyyy-MM-dd HH:mm:ss (空 = 服务端当前时刻) */
    PUNCH_TIME_INVALID("ATT-1022", "打卡时间 {} 不是合法的 yyyy-MM-dd HH:mm:ss"),

    /** 日期格式闸 (yyyy-MM-dd) */
    DATE_INVALID("ATT-1030", "日期 {} 不是合法的 yyyy-MM-dd"),

    /** 区间起不大于止 */
    DATE_RANGE_INVALID("ATT-1031", "结束日期 {} 早于开始日期 {}"),

    /** 同步重算区间上限 (超出应分段; 异步任务队列 tcenter 族复刻排除) */
    RECALC_RANGE_TOO_LONG("ATT-1032", "重算区间至多 {} 天"),

    /** 员工未挂任何考勤组, 无上下班基准时刻不可日结 */
    EMPLOYEE_NO_GROUP("ATT-1033", "员工未加入任何考勤组，无法计算日汇总"),

    /** 单人单日明细查无 (先重算再查) */
    DAILY_NOT_FOUND("ATT-1034", "该员工当日无日汇总记录，请先执行重算"),

    /** 年度写侧严闸 (月重算/单人月明细/假期余额共用; 读报表筛选非法折「未筛选」不走本码) */
    PERIOD_YEAR_INVALID("ATT-1035", "年份 {} 不是合法的 {}~{} 整数"),

    /** 月份写侧严闸与单人月明细闸 (1~12) */
    PERIOD_MONTH_INVALID("ATT-1036", "月份 {} 不是 1~12 的整数"),

    /** 单人当月明细查无 (先重算再查, 对齐 ATT-1034 口径) */
    MONTHLY_NOT_FOUND("ATT-1037", "该员工当月无月汇总记录，请先执行月重算"),

    /** 假期类型码值闸 (AttendanceLeaveTypeEnum: 1年假/2调休假/3事假/4病假, 见 V113) */
    BALANCE_TYPE_INVALID("ATT-1038", "假期类型须为已启用的假期类型 (1~14, 码位对齐假种字典)"),

    /** 授予天数闸 (0~366 整天〔自研定案: 请假单无半天粒度, 余额不做小数) */
    BALANCE_DAYS_INVALID("ATT-1039", "授予天数 {} 不是 0~{} 的整数"),

    /**
     * 门户自助身份闸 (V112): 会话 sys_user 未绑定员工档案 (hros_employee.sys_user_id 桥接列为空/无员工)。
     * 自助端点身份只认会话反查、禁前端传 id, 反查不到即本码 —— 不是「查无」而是「无自助资格」。
     */
    SELF_NOT_BOUND("ATT-1040", "当前账号未绑定员工档案，无法使用自助考勤"),

    /** 假期额度行编辑/删除对象查无 (含逻辑删 / id 非数字) */
    BALANCE_NOT_FOUND("ATT-1041", "假期额度行不存在或已删除"),

    /** 员工×假种×年度 额度行唯一 (未删行内, 编辑排除自身; DB partial unique 兜底) */
    BALANCE_DUPLICATE("ATT-1042", "员工 {} 的 {} 年度「{}」已有额度行，请编辑而非重复新增"),

    /** 班次不存在 (含逻辑删 / id 非数字) */
    SHIFT_NOT_FOUND("ATT-1044", "班次不存在或已删除"),

    /** 班次名未删行内唯一 (编辑排除自身) */
    SHIFT_NAME_DUPLICATE("ATT-1045", "班次名称「{}」已存在"),

    /** 班次仍被考勤组挂接不可删 (先改组挂接) */
    SHIFT_HAS_GROUPS("ATT-1046", "班次「{}」仍被 {} 个考勤组使用，不可删除"),

    /** 班次类型 1工作班/2休息班 */
    SHIFT_TYPE_INVALID("ATT-1047", "班次类型须为 1=工作班 / 2=休息班"),

    /** 班次工时闸 (0~24, 一位小数) */
    SHIFT_HOURS_INVALID("ATT-1048", "班次工时 {} 不是 0~24 的一位小数"),

    /** 组挂接班次必填 (V144: 时刻真源在班次, 组不再存时刻) */
    GROUP_SHIFT_REQUIRED("ATT-1049", "考勤组必须挂接班次"),

    /** 打卡时刻超出班次可打卡时段 (card_start~card_end, card_end ≤ card_start 为次日语义) */
    PUNCH_OUT_OF_WINDOW("ATT-1050", "打卡时刻 {} 不在可打卡时段 {}~{} 内"),

    /** 班段值域闸 (1~3) */
    PUNCH_STAGE_INVALID("ATT-1051", "打卡班段须为 1~{} 的整数"),

    /** 打卡地点不存在 (含逻辑删 / id 非数字) */
    CARD_POINT_NOT_FOUND("ATT-1052", "打卡地点不存在或已删除"),

    /** 打卡地点名未删行内唯一 (编辑排除自身) */
    CARD_POINT_NAME_DUPLICATE("ATT-1053", "打卡地点「{}」已存在"),

    /** 打卡 WiFi 不存在 (含逻辑删 / id 非数字) */
    CARD_WIFI_NOT_FOUND("ATT-1054", "打卡 WiFi 不存在或已删除"),

    /** WiFi ssid+mac 未删行内唯一 (编辑排除自身) */
    CARD_WIFI_DUPLICATE("ATT-1055", "WiFi「{}」已存在相同 MAC 记录"),

    /** 节假日日期未删行内唯一 */
    HOLIDAY_DATE_DUPLICATE("ATT-1056", "日期 {} 已存在节假日记录，请编辑而非重复新增"),

    /** 节假日不存在 (含逻辑删 / id 非数字) */
    HOLIDAY_NOT_FOUND("ATT-1057", "节假日记录不存在或已删除"),

    /** 组级特殊日期 未删行内唯一 (组×日期) */
    SPECIAL_DAY_DUPLICATE("ATT-1058", "该日期已存在特殊日期记录，请编辑而非重复新增"),

    /** 组级特殊日期对象查无 (含逻辑删 / id 非数字) */
    SPECIAL_DAY_NOT_FOUND("ATT-1059", "特殊日期记录不存在或已删除"),

    /** 打卡来源值域闸 (1~4, AttendancePunchSourceEnum) */
    PUNCH_SOURCE_INVALID("ATT-1060", "打卡来源须为 1~4 的整数"),

    /** 打卡地点参数闸 (经纬度小数解析 / 范围 1~{} 米) */
    CARD_POINT_VALUE_INVALID("ATT-1061", "打卡地点参数非法: {}"),

    /** 日历类类型码值闸 (节假日 1休/2班、组级特殊日期 1无需打卡/2需打卡共用) */
    DAY_TYPE_INVALID("ATT-1062", "类型 {} 不是合法档位"),

    /** 迟到宽限闸 (0~120 分钟) */
    GRACE_INVALID("ATT-1063", "迟到宽限 {} 不是 0~{} 的整数"),

    /** 假种字典查无/停用 (发起请假/余额操作入口闸) */
    LEAVE_TYPE_NOT_FOUND("ATT-1064", "假期类型 {} 不存在或已停用"),

    /** 假种字典行编辑对象查无 */
    LEAVE_TYPE_ROW_NOT_FOUND("ATT-1065", "假期类型记录不存在或已删除"),

    /** 假期方案查无 (编辑对象) */
    SCHEMA_NOT_FOUND("ATT-1066", "假期方案不存在或已删除"),

    /** 假期方案假种重复 (每假种一版) */
    SCHEMA_DUPLICATE("ATT-1067", "假期类型 {} 已有方案，请编辑而非重复新增"),

    /** 年资档非法 (空档/乱序/负数) */
    SCHEMA_TIERS_INVALID("ATT-1068", "年资档须为 [{minYears, days}] 升序且天数为正"),

    /** 余额流水对象查无 (销假回滚/明细入口) */
    BALANCE_LOG_NOT_FOUND("ATT-1069", "余额流水不存在或已删除"),

    /** 手动调整天数闸 (非零带符号) */
    BALANCE_ADJUST_INVALID("ATT-1070", "调整天数非法: {}"),

    /** 扣减超余额 (手动扣减闸; 流水派生余额) */
    BALANCE_INSUFFICIENT("ATT-1071", "假期余额不足: 当前剩余 {}"),

    /** 销假原单闸 (ext.originFormId 须指向申请人本人已通过的请假单; 2026-11-01 起非额度假种也可销) */
    CANCEL_ORIGIN_INVALID("ATT-1072", "销假引用的原请假单不存在、未通过或不是本人的请假单"),

    /** 排班对象查无 (编辑/删除入口) */
    SCHEDULE_NOT_FOUND("ATT-1073", "排班记录不存在或已删除"),

    /** 排班日期区间闸 (止早于起/跨度超限) */
    SCHEDULE_RANGE_INVALID("ATT-1074", "排班日期区间非法: {}"),

    /** 周期计划查无 (铺排/编辑入口) */
    PLAN_NOT_FOUND("ATT-1075", "周期排班计划不存在或已删除"),

    /** 周循环序列非法 (非 7 位/班次查无) */
    PLAN_SEQ_INVALID("ATT-1076", "周循环班次序列须为 7 位且班次存在"),

    /** 排班组闸 (排班/铺排只对排班制组 attendance_type=2) */
    SCHEDULE_GROUP_TYPE_INVALID("ATT-1077", "考勤组 {} 非排班班制，不支持排班"),

    /** 调换班 ext 缺必填 (workDate/targetShiftId) */
    SHIFT_EXCHANGE_EXT_INVALID("ATT-1078", "调换班申请缺少必填项: {}"),

    /** 非在职员工闸 (考勤联动: work_status 不在 1~3 = 已离职/待入职/未填写; 挂组与设班共用) */
    EMPLOYEE_NOT_ON_DUTY("ATT-1079", "员工「{}」非在职（已离职/待入职），不能挂组或排班"),
    EXPORT_PATH_TRAVERSAL("ATT-1080", "考勤导出路径非法"),
    EXPORT_PATH_INVALID("ATT-1081", "考勤导出下载路径非法"),

    /** 封账锁 (V292 组维度重写): 员工当前考勤组×月已封账锁管理端补录/重算/调整/确认/通知 */
    MONTH_LOCKED("ATT-1082", "「{}」{}年{}月考勤已封账，不能补录打卡、重算或调整，请先解封"),

    /** 调休余额按分钟不透支 (V201 B3/C8: 请调休假回写扣减命中即拒, 整单回滚审批) */
    BALANCE_MINUTES_INSUFFICIENT("ATT-1083", "调休余额不足：当前剩余 {} 分钟"),

    /** 人事改判可改列闸 (V202) */
    ADJUST_FIELD_INVALID("ATT-1085", "改判列「{}」不可改，可改列: {}"),

    /** 改判/解封理由必填 (V202 留痕非空) */
    ADJUST_REMARK_REQUIRED("ATT-1086", "改判/解封须填写理由"),

    /** 改判值闸 (非实出勤列非负整数; 实出勤列非负数且最多 3 位小数) */
    ADJUST_VALUE_INVALID("ATT-1087", "改判值 {} 非法（非实出勤列须为非负整数，实出勤列须为非负数且最多 3 位小数）"),

    /** 年假自动配给闸 (配给刀: 方案不存在 / auto_grant 或 enabled 未开) */
    SCHEMA_AUTO_GRANT_OFF("ATT-1088", "年假方案不存在或未开启自动配给"),

    /** 年假自动配给年度闸 (配给刀手动触发口) */
    AUTO_GRANT_YEAR_INVALID("ATT-1089", "配给年度 {} 不是合法的 {}~{} 整数"),

    /** 管理补录无组闸 (F-D7: 口述规则「未分组拒打卡」收编管理补录口; 无组无班次锚, 补录无意义) */
    PUNCH_NO_GROUP("ATT-1090", "员工「{}」未挂考勤组，不能补录打卡，请先挂组"),

    /** 模拟清理范围闸 (V218 让号: 不点名员工的全库模拟数据清理须显式确认) */
    SIMULATE_CLEANUP_CONFIRM_REQUIRED("ATT-1092", "全库模拟数据清理须显式确认 (confirmAll=true)"),

    /** 模拟清理员工闸 (V218 让号: employeeId 传了但解析失败) */
    SIMULATE_CLEANUP_EMPLOYEE_INVALID("ATT-1093", "清理范围员工 id 非法: {}"),

    /** 封账月份闸 (V222 统一结算: 正式月度考勤表只针对已结束自然月, 当月/未来月不封账) */
    SEAL_MONTH_NOT_CLOSED("ATT-1094", "{}-{} 月尚未结束，正式考勤表只能封已结束的月份"),

    /** 自助请假试算自然日跨度防呆 (2026-11-07 域边界从严刀自持: 镜像审批发起口 APR-1083 防读端点逐日查库,
     *  模板与 APR-1083 同形保文案不变; 上限 AttendanceProps.estimateMaxNaturalDays 与 oa.approval.max-duration-days 两处对齐) */
    ESTIMATE_RANGE_INVALID("ATT-1095", "时长折算失败: {}"),

    /** 日级调整值域闸 (刀 E 四闸之一: 未登记码折拒; 请假类不进值域, 涉余额一律走审批流程) */
    ADJUST_DAY_VALUE_INVALID("ATT-1096", "调整值 {} 不在值域内（出差/外出/免计正常/缺勤，请假类不走调整）"),

    /** 日级调整理由必填闸 (刀 E 四闸之一; 审批回写传单据事由) */
    ADJUST_REASON_REQUIRED("ATT-1097", "调整理由为必填"),

    /** 改判置位闸 (刀 B): 该月存在人事改判时, 重算默认拒 (避免无声冲销改判), 须显式带覆盖参数 */
    RECALC_OVERRIDES_ADJUST("ATT-1102", "员工「{}」{}年{}月存在 {} 次人事改判，重算会覆盖改判结果；确认要覆盖请显式选择覆盖"),

    /** 考勤组补卡配置值域闸 (G11 2026-11-14): 次数上限/可补天数不得为负 (0 有语义: 不限 / 仅当天) */
    GROUP_PATCH_CARD_INVALID("ATT-1103", "补卡配置不能为负数（次数上限 0 = 不限，可补天数 0 = 仅当天）"),

    /** 铺排周数值域闸 (F11): 显式拒替代原 Math.min 静默截断, 下沿一并拒 (原 weeks=0 静默铺零格) */
    PLAN_RUN_WEEKS_MAX("ATT-1104", "铺排周数须为 1~{} 周"),

    /** 自助打卡间隔闸 (F12) / 摘人待确认闸 (D7) / 出过工资单的考勤组只能停用的删组闸 (D5) */
    PUNCH_TOO_FREQUENT("ATT-1105", "打卡间隔过短，请稍后再试"),
    MEMBER_DETACH_UNSETTLED("ATT-1106", "员工「{}」当月或上一个月工资单未封账或未生成，确认要摘出考勤组吗"),
    GROUP_HAS_SALARY_ORDERS("ATT-1107", "该考勤组已生成过工资单，不可删除，只能停用"),
    // V292 整组封账与解封预检
    SEAL_MEMBER_MONTHLY_MISSING("ATT-1108", "封账前置未通过：以下在册成员当月无月报，请先重算月报：{}"),
    SEAL_MEMBER_UNCONFIRMED("ATT-1109", "封账前置未通过：以下在职成员当月未确认，请先重新发起确认：{}"),
    SEAL_RESIGNED_UNCONFIRMED("ATT-1110", "封账前置未通过：以下当月离职成员有未结清款项且未确认，请先重新发起确认：{}"),
    SEAL_DRY_RUN_MISMATCH("ATT-1111", "封账干跑比对不一致，以下成员月报数字与按现行规则重算结果不符，请先重算并重新发起确认：{}"),
    GROUP_MONTH_NOT_SEALED("ATT-1112", "考勤组「{}」{}-{} 月尚未封账，不能解封"),
    GROUP_MONTH_ALREADY_SEALED("ATT-1113", "考勤组「{}」{}-{} 月已封账，不能重复封账"),
    PAYROLL_MONTH_SEALED("ATT-1114", "考勤组「{}」{}-{} 月计薪已封账，不可解封"),
    GROUP_RECALC_CONFIRMED("ATT-1115", "本组当月有已确认人员，重算将退回未确认，请确认：{}"),
    MONTH_PARAM_INVALID("ATT-1116", "月份 {} 不是合法的 YYYY-MM 格式"),
    GROUP_ZONE_MIXED("ATT-1117", "同一考勤组不能混有镇江保密区和普通部门人员，请分开建组"),
    LEAVE_TYPE_NAME_DUPLICATE("ATT-1118", "假期类型名称「{}」已存在"),
    LEAVE_TYPE_NOT_DELETABLE("ATT-1119", "假期类型「{}」不支持删除"),
    LEAVE_TYPE_IN_USE("ATT-1120", "假期类型「{}」已被{}使用，不能删除"),
    GROUP_BASE_INVALID("ATT-1121", "所选基地不存在或未启用基地经营核算"),
    GROUP_BASE_IMMUTABLE("ATT-1122", "考勤组归属基地创建后不可变更"),
    GROUP_BASE_MEMBER_MISMATCH("ATT-1123", "基地考勤组只能包含本基地组织树下人员，不能混入总部、保密区或其他基地成员：{}"),
    HQ_GROUP_BASE_MEMBER_FORBIDDEN("ATT-1124", "已启用基地经营核算的基地成员不能加入总部或保密区考勤组：{}"),
    SCHEDULE_PERIOD_SEALED("ATT-1125", "考勤组「{}」{}年{}月排班周期已封账，不能修改排班，请先解封"),
    SCHEDULE_SELF_NOT_EMPTY("ATT-1126", "当日已有考勤排班，不能自助选班"),
    SCHEDULE_SELF_LOCKED("ATT-1127", "今日已产生打卡流水，不能再改选自选班次"),
    SCHEDULE_SELF_SHIFT_INVALID("ATT-1128", "自助选班只能选择工作班次"),
    SCHEDULE_SELF_FORBIDDEN("ATT-1129", "当前考勤组不支持自助选班"),
    SCHEDULE_IMPORT_INVALID("ATT-1130", "排班导入文件格式不正确：{}"),
    SCHEDULE_IMPORT_ROW_INVALID("ATT-1131", "{}"),
    REST_SHIFT_NOT_FOUND("ATT-1132", "班次库未维护唯一的休息班，请先维护「休息」或「休息班」类班次"),
    SCHEDULE_PLAN_REST_SHIFT_REQUIRED("ATT-1133", "考勤组「{}」班次库未维护唯一的休息班，无法铺排休位，请先维护休息班"),
    SCHEDULE_SELF_SHIFT_NOT_ALLOWED("ATT-1134", "该班次不在当前考勤组的可选班次范围内");
    private final String code;
    private final String message;
    AttendanceErrorCode(String code, String message) { this.code = code; this.message = message; }
    @Override public String code() { return code; }
    @Override public String message() { return message; }
}
