package com.jc.oa.hros.payroll;

/**
 * 薪酬项目组件化刀常量 (2026-11-09; 同域 Constants 多文件, 红线 C21 —— PayrollConstants 已近 300 行线):
 * 考勤未封账预警词面 (V292 逐人 archive_status 落档态退役, 封账态单源 = hros_att_group_month) /
 * 引擎计算依据与缺数据警告文案 / 结果警告清单格式。
 */
public final class PayrollEngineConstants {

    // ==== 考勤未封账预警词面 (V292 SAL-1133 事前版; 人名 + 原因, 超量截断) ====

    public static final String GATE_DRAFT = "%s（考勤还没封账）";
    /** 任务量结闸 (D 刀 SAL-1120): 每个项目一段「A项目 10 月量未结：任务…」, 多项目「；」连 */
    public static final String GATE_TASK_SEGMENT = "%s %d 月量未结：%s";
    public static final String GATE_TASK_MORE = "%s 等 %d 个任务";
    public static final String LIST_JOIN = "、";
    /** 多行依据/多段清单连词 (依据行间、多项目段间) */
    public static final String LIST_SEGMENT_JOIN = "；";
    /** 任务展示名回落连字 (「项目名×基地名」V219 展示口径, 单源 PayrollCalcSupport.taskRefName) */
    public static final String REF_NAME_JOIN = "·";
    /** 明细 refType: 任务 (breakdown 行, D 刀) */
    public static final String REF_TYPE_TASK = "task";
    public static final String LIST_MORE = "%s 等 %d 人";
    /** 清单截断上限 (错误文案 / 警告清单同口径) */
    public static final int LIST_LIMIT = 10;
    /** 日报结算锁定前核对 (SAL-1129): 每行「姓名 列值 X / 结算 Y」, 多行「、」连 */
    public static final String GATE_DAILY_SETTLE_MISMATCH_LINE = "%s 列值 %s / 结算 %s";
    /** 日报结算未确认事前预警固定文案 (SAL-1128 事前版, V287) */
    public static final String GATE_DAILY_SETTLE_WARN = "该月日报结算未确认，点整批计算会被拒绝，请先到「考勤 → 日报结算」确认";

    // ==== 项目配置闸 (SAL-1117 参数) ====

    public static final String CONFIG_NEED_BASE = "事假/病假扣除要选日工资基数项（如基本工资、岗位津贴、房补）";
    public static final String CONFIG_NEED_FULL = "日报及迟到早退扣款要选全勤奖项";
    public static final String CONFIG_BAD_BIND = "「%s」不能绑（要选启用中的固定值应发项目，且不能是自己）";
    /** v7 参数值域词 (B 刀配置下沉; 原 V228 企业设置 SAL-1095/1096 口径并入 SAL-1117) */
    public static final String CONFIG_BAD_PERCENT = "病假比例 %s 不合法（须为 0~1 之间的小数，如 0.4）";
    public static final String CONFIG_BAD_PARAM = "%s %s 不合法（须为非负金额且不超过 %s）";
    public static final String CONFIG_LABEL_SENIORITY = "工龄系数";
    public static final String CONFIG_LABEL_OT_WAGE = "加班时薪";
    /** 项目绑定价闸 (D 刀 V234: kind 9 超量绩效 + kind 1 prjFixed, 同并 SAL-1117) */
    public static final String CONFIG_OVER_NEED_PROJECT = "超量绩效要选绑定项目";
    public static final String CONFIG_OVER_NEED_PRICE = "超量绩效要按单位单价表逐个填单价";
    public static final String CONFIG_FIXED_NEED_BOTH = "按项目带出要选绑定项目，并把各单位固定值填齐";
    public static final String CONFIG_BAD_PROJECT = "绑定项目「%s」不存在或已删";
    public static final String CONFIG_DUP_UNIT = "单位「%s」重复了";
    public static final String CONFIG_LABEL_UNIT_PRICE = "单位单价（%s）";
    public static final String CONFIG_LABEL_UNIT_FIXED = "单位固定值（%s）";
    public static final String CONFIG_BLANK_UNIT = "单位名不能为空";
    /** 比例×基数闸 (kind 11, 1a 刀 V248 五险并入) */
    public static final String CONFIG_RATE_NEED_BASE = "比例×基数要选付款基数项目（如社保基数、公积金基数）";
    public static final String CONFIG_RATE_NEED_RATE = "比例×基数要填比例（如养老个人 0.08）";
    public static final String CONFIG_BAD_RATE = "比例 %s 不合法（须为 0~1 之间的小数，如 0.08）";
    public static final String CONFIG_RATE_DUP_GROUP = "同一薪资组只许一条覆写";
    public static final String CONFIG_BAD_RATE_GROUP = "覆写的薪资组「%s」不存在或已删";
    /** 计时工资闸 (kind 12, 1c 刀 V250 原 hros_sal_time_plan 收编) */
    public static final String CONFIG_HOUR_WAGE_NEED_BASE = "计时工资要选时薪项目（逐人时薪住薪资档案）";
    /** 统计(合计)闸 (kind 13, 薪资统计列刀 V268) */
    public static final String CONFIG_STAT_NEED_SOURCE = "统计(合计)要至少选一个源项目";
    public static final String CONFIG_STAT_BAD_SOURCE = "「%s」不能作为统计源（要选启用中的项目，不能是本项自己，也不能再选统计项）";
    public static final String CONFIG_STAT_BAD_OP = "统计方式「%s」不支持（现在只支持求和 SUM）";
    /** 统计方式唯一合法值 (statOp 缺省与引擎分派单源) */
    public static final String STAT_OP_SUM = "SUM";

    // ==== 缺数据警告 (记 0 + 进结果警告清单, 共识 11) ====

    public static final String WARN_NO_ATT = "没有已落档的考勤月报，没算";
    public static final String WARN_NO_HIRE_DATE = "缺入职日期，没算";
    public static final String WARN_NO_DAY_WAGE_BASE = "没绑日工资基数项，没算";
    public static final String WARN_DAY_WAGE_ZERO = "日工资基数或全月应出勤天数是 0，没算";
    public static final String WARN_NO_FULL_ATTENDANCE = "没绑全勤奖项，全勤扣除没算";
    public static final String WARN_NO_FULL_SHOULD_DAYS = "没有全月应出勤天数（员工未挂考勤组），没算";
    /** kind 9 超量绩效 (D 刀 §6.4 引擎级兜底: 闸后人无当月量结行) */
    public static final String WARN_NO_OVER_QTY = "未量结/当月无量";
    /** kind 11 比例×基数 (1a 刀) */
    public static final String WARN_RATE_NO_BASE = "没绑基数项目，没算";
    public static final String WARN_RATE_BASE_MISSING = "本单没有这个基数项目列，没算";
    public static final String WARN_RATE_NO_RATE = "没填比例，没算";
    public static final String BASIS_RATE = "基数 %s × 比例 %s";
    public static final String BASIS_RATE_NO_ENROLL = "基数为 0（未参保），不算";
    public static final String WARN_NO_PRJ_BOUND = "没绑约定项目，没算";
    public static final String WARN_UNIT_NO_PRICE = "单位「%s」没配单价，该单位没算";
    /** kind 12 计时工资 (1c 刀 V250) */
    public static final String WARN_TIMED_NO_BASE = "没绑时薪项目，没算";
    public static final String WARN_TIMED_BASE_MISSING = "本单没有这个时薪项目列，没算";
    /** kind 13 统计(合计) (薪资统计列刀 V268) */
    public static final String WARN_STAT_NO_SOURCE = "没配统计源项目，没算";
    public static final String WARN_STAT_SOURCE_MISSING = "本单缺统计源项目列，按 0 求和";
    /** kind 14/15 扣款补项 (V284) */
    public static final String WARN_LEAVE_UNCONFIRMED = "离职单未确认，未折算";
    public static final String WARN_HIRE_AFTER_LEAVE = "入职日晚于最后工作日，没算";
    public static final String WARN_LEAVE_WINDOW_EMPTY = "在职窗口为空，没算";
    /** kind 16 日报扣款 (V287): 起算月及以后没进结算 = 记 0 + 警告 */
    public static final String WARN_DAILY_SETTLE_ABSENT = "没进本月日报结算（未挂考勤组），没算";
    /** 结果警告清单行: 员工 · 项目：原因 */
    public static final String WARN_LINE = "%s · %s：%s";
    /** 结果警告清单截断尾行 */
    public static final String WARN_MORE = "另有 %d 条同类提示，打开计薪单明细看";

    // ==== 计算依据 (金额用 toPlainString 原样出, 不做千分位) ====

    public static final String BASIS_SENIORITY = "入职 %s，满 %d 年 × %s 元/年";
    public static final String BASIS_PERSONAL_LEAVE = "事假 %s 天 × 日工资 %s（基数 %s ÷ 全月应出勤 %d 天）";
    public static final String BASIS_SICK_LEAVE = "病假 %s 天 × 日工资 %s × 病假比例 %s（基数 %s ÷ 全月应出勤 %d 天）";
    public static final String BASIS_OVERTIME = "加班折钱 %d 分钟 ÷ 60 × 加班时薪 %s 元/小时";
    public static final String BASIS_FULL = "全勤，全勤奖 %s 不扣";
    public static final String BASIS_LATE_ONCE = "迟到早退 1 次，扣全勤奖 %s 的 10%%";
    public static final String BASIS_LATE_MANY = "迟到早退 %d 次，全勤奖 %s 全扣";
    public static final String BASIS_ABSENT = "缺勤 %d 天，全勤奖 %s 全扣";
    public static final String BASIS_PERSONAL_OVER = "事假 %s 天超过 1 天，全勤奖 %s 全扣";
    public static final String BASIS_TAX = "%s，本月应税 %s";
    // 入职折算扣款 (kind 10, C 刀 §7.4): 中途入职扣款行 / 整月在职不折 (记 0 不算警告)
    public static final String BASIS_HIRE_PRORATE = "在职应出勤%d ÷ 全月应出勤%d，折扣 %s × %d/%d";
    public static final String BASIS_HIRE_PRORATE_FULL_MONTH = "整月在职，不折";
    // 扣款补项 (kind 14/15, V284): 旷工扣款行 / 离职折算三态 (折算 / 整月不折 / 月末后不折)
    public static final String BASIS_ABSENT_DEDUCT = "缺勤 %s 天 × 日工资 %s（基数 %s ÷ 全月应出勤 %d 天）";
    public static final String BASIS_LEAVE_PRORATE = "实际在职应出勤%d ÷ 入职后应出勤%d，折扣 %s × %d/%d";
    public static final String BASIS_LEAVE_PRORATE_FULL_MONTH = "整月在职，不折";
    public static final String BASIS_LEAVE_PRORATE_AFTER_MONTH = "最后工作日不早于月末，不折";
    /** 日报扣款 (kind 16, V287): 已确认结算的迟交/漏交次数词面 */
    public static final String BASIS_DAILY_SETTLE = "日报结算 %d-%02d：迟交 %d 次 / 漏交 %d 次";
    // 超量绩效 (kind 9, D 刀 §7.1): 逐任务行「任务 方：超量40方 × 12元 = 480元」, 多行「；」连
    public static final String BASIS_OVER_QTY_LINE = "%s %s：超量%s%s × %s元 = %s元";
    // 固定绩效带出 (kind 1 prjFixed, D 刀 §7.2): 生成期带出依据; 多单位候选时注明主任务取法 (§6.2)
    public static final String BASIS_PRJ_FIXED = "按项目带出：%s %s %s元";
    public static final String BASIS_PRJ_FIXED_MAIN = "（多单位取当月主做方量）";
    /** 计时工资 (kind 12, 1c 刀 V250): 时薪 × 月计薪工时 */
    public static final String BASIS_TIMED_WAGE = "时薪 %s 元/小时 × 月计薪 %s 小时";
    /** 统计(合计) (kind 13, V268): 逐源「名称 金额」, 「+」连 */
    public static final String BASIS_STAT = "合计 %s";
    public static final String BASIS_STAT_PART = "%s %s";
    public static final String STAT_PART_JOIN = " + ";

    private PayrollEngineConstants() {
    }
}
