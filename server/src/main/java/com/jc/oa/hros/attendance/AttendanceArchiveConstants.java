package com.jc.oa.hros.attendance;

import java.util.List;

/**
 * 考勤月报·封账·网格常量 (工资考勤全链刀②; 自 AttendanceConstants 分文件防 300 行, 同域多文件 红线 21)。
 * 封账写权限点 / G1 计次阈值 / 改判可改列 / 封账清零备注 / 月报网格与 xlsx 导出词面。
 */
public final class AttendanceArchiveConstants {

    // ==== 写权限点 (@RequiresPoint 引用; 一期 admin 基线持有) ====
    /** 人事封账/解封/改判点 (seal / unseal / adjust 共用; V292 封账按组, 行级财务落档点已下线) */
    public static final String MONTHLY_SEAL_POINT = "attendance.monthly.seal";

    // ==== 读键 ====
    /** 月报网格读键 (GET /api/attendance/monthly/grid, 人×日格 + 行汇总) */
    public static final String KEY_MONTHLY_GRID = "attendanceMonthlyGrid";
    /** 月报留痕读键 (GET /api/attendance/monthly/adjust-logs) */
    public static final String KEY_MONTHLY_ADJUST_LOGS = "attendanceMonthlyAdjustLogs";

    // ==== G1 迟到计次阈值 / 满勤日分钟回落已迁 AttendanceProps (oa.attendance.*, 2026-11 配置化刀) ====

    // ==== 余额流水 (V201) ====
    /** 变动类型 7 = 封账清零 (与手动清零 4 分码; 词面 AttendanceBalanceChangeEnum.SEAL_CLEAR) */
    public static final int BALANCE_SEAL_CLEAR = 7;
    public static final String REMARK_SEAL_CLEAR = "月报封账: 调休余额清零折加班补助";
    public static final String REMARK_COMP_LEAVE_DEDUCT = "调休假审批扣减";

    // ==== 改判可改列 (AttendanceMonthlyAdjustRequest.field 值域; 与月报视图键同名) ====
    public static final String FIELD_LATE_COUNT = "lateCount";
    public static final String FIELD_LATE_MINUTES = "lateMinutes";
    public static final String FIELD_EARLY_COUNT = "earlyCount";
    public static final String FIELD_EARLY_MINUTES = "earlyMinutes";
    public static final String FIELD_MISS_CARD_COUNT = "missCardCount";
    public static final String FIELD_ABSENT_DAYS = "absentDays";
    public static final String FIELD_ATTEND_DAYS = "attendDays";
    public static final String FIELD_SHOULD_DAYS = "shouldDays";
    /** 改判可改列清单文案 (错误码 ATT-1087 带出) */
    public static final String TEXT_ADJUST_FIELDS =
            "lateCount/lateMinutes/earlyCount/earlyMinutes/missCardCount/absentDays/attendDays/shouldDays";

    // ==== 加班/请假单 ext 键 (与 approval 域 ApprovalConstants 分域各自常量) ====
    public static final String EXT_KEY_START_TIME = "startTime";
    public static final String EXT_KEY_END_TIME = "endTime";
    public static final String EXT_KEY_HOURS = "hours";

    // ==== 月报网格日格文案 (除正常 √ 外一律两字, 读表不用对照图例) ====
    public static final String GRID_NORMAL = "√";
    public static final String GRID_ABSENT = "旷工";
    public static final String GRID_MISS_CARD = "缺卡";
    public static final String GRID_LATE = "迟到";
    public static final String GRID_EARLY = "早退";
    /** 同一天既迟到又早退 */
    public static final String GRID_LATE_EARLY = "迟退";
    public static final String GRID_TRIP = "公差";
    public static final String GRID_EMPTY = "";
    /** 请假日格: 假种两字简称 (AttendanceLeaveTypeEnum.gridText), 查无假种折「请假」 */
    public static final String GRID_LEAVE_FALLBACK = "请假";
    public static final String GRID_ROW_DAILY = "日常";
    public static final String GRID_ROW_OVERTIME = "加班";

    // ==== xlsx 导出 (两页: 月报网格 + 年假统计; 模板 考勤月报模板.xlsx) ====
    public static final String XLSX_TITLE_TEMPLATE = "%d年%02d月考勤加班统计表";
    public static final String XLSX_PERIOD_TITLE_TEMPLATE = "%d年%02d月考勤加班统计表（%s~%s）";
    public static final String XLSX_SHEET_MONTH_TEMPLATE = "%d月";
    public static final String XLSX_SHEET_ANNUAL = "年假统计";
    public static final String XLSX_ANNUAL_TITLE_TEMPLATE = "%d年假统计计算";
    public static final String XLSX_ANNUAL_DAYS_TEMPLATE = "%d年假天数";
    public static final String XLSX_MONTH_COL_TEMPLATE = "%d月";
    public static final String XLSX_HEAD_SEQ = "序号";
    public static final String XLSX_HEAD_NAME = "姓名";
    public static final String XLSX_HEAD_WEEKDAY = "星期";
    public static final String XLSX_HEAD_DATE = "日期";
    public static final String XLSX_HEAD_ATTEND = "出勤";
    public static final String XLSX_HEAD_LEAVE_MIN = "请假/min";
    public static final String XLSX_HEAD_OVERTIME_MIN = "加班/min";
    public static final String XLSX_HEAD_ABSENT = "缺勤";
    public static final String XLSX_HEAD_LATE_EARLY = "迟到早退";
    public static final String XLSX_HEAD_TRIP = "公差";
    public static final String XLSX_HEAD_REMARK = "备注";
    public static final String XLSX_HEAD_HIRE_DATE = "入职时间";
    public static final String XLSX_HEAD_LAST_YEAR_LEFT = "去年剩余年假";
    public static final String XLSX_HEAD_TOTAL = "总计";
    public static final String XLSX_HEAD_ANNUAL_LEFT = "剩余年假";
    /** 周几单字 (周一..周日, DayOfWeek.getValue()-1 下标) */
    public static final String[] XLSX_WEEKDAYS = {"一", "二", "三", "四", "五", "六", "日"};
    /** 备注明细模板: 「MM.dd假种N.N小时」/「MM.dd迟到Nmin」/「MM.dd早退Nmin」/「MM.dd缺卡」 */
    public static final String REMARK_LEAVE_TEMPLATE = "%s%s%s小时";
    public static final String REMARK_LATE_TEMPLATE = "%s迟到%dmin";
    public static final String REMARK_EARLY_TEMPLATE = "%s早退%dmin";
    public static final String REMARK_MISS_TEMPLATE = "%s缺卡";
    public static final String REMARK_ABSENT_TEMPLATE = "%s旷工";
    public static final String REMARK_SEP = "、";
    public static final String REMARK_DAY_FORMAT = "%02d.%02d";
    public static final String XLSX_NAME_TEMPLATE = "考勤月报_%d-%s.xlsx";
    public static final String XLSX_REL_TEMPLATE = "attendance-export/%s/%s_%s.xlsx";
    public static final String XLSX_BASE_REL_TEMPLATE = "attendance-export/base-%d/%s/%s_%s.xlsx";

    // ==== 回写日志模板 (加班/出差外出 Notifier) ====
    public static final String LOG_OVERTIME_NO_TIME =
            "审批通过回写: 加班单 {} 无开始/结束时刻, 不入账 (加班唯一来源 = 带时刻的加班单)";
    public static final String LOG_OVERTIME_NO_OFF_CARD =
            "审批通过回写: 加班单 {} 当天 {} 下班卡未到, 暂不入账";
    public static final String LOG_OVERTIME_CREDITED =
            "审批通过回写: 加班单 {} 按打卡计时 {} 分钟, 1:1 转入调休余额";
    public static final String LOG_OVERTIME_ALREADY =
            "审批通过回写: 加班单 {} 已有转入流水, 幂等跳过";
    public static final String LOG_SEAL_CLEARED =
            "月报封账: 员工 {} {}-{} 调休余额 {} 分钟 → 加班补助 min, 余额清零";
    public static final String LOG_SEAL_SETTLED_SKIP =
            "月报封账: 员工 {} {}-{} 已结算过折钱 (pay_settled_at 非空), 重封账不重复折钱";

    // ==== 封账干跑 / 行视图动作 (V292 整组封账: 预演并入 seal 干跑, 行级封账/落档/解封动作下线) ====

    /** 封账摘要格式 (干跑比对: 原 11 列 + payroll 引擎消费 4 列; 实出勤 %s = 三位小数定宽, 字段序见 AttendanceMonthlySealSupport.digest) */
    public static final String SEAL_DIGEST_FORMAT =
            "%d|%s|%d|%d|%d|%d|%d|%d|%d|%d|%d|%s|%s|%d|%d";

    /** 月报行可用动作键 (与 web data/attendanceMonthly.ts 的 ROW_ACTIONS 同词面; 行按钮同源) */
    public static final String ACT_DETAIL = "detail";
    public static final String ACT_RECALC = "recalc";
    public static final String ACT_ADJUST = "adjust";
    public static final String ACT_CONFIRM = "confirm";
    /** 未封账且已确认行可用动作 (顺序即按钮顺序) */
    public static final List<String> ACTS_OPEN = List.of(ACT_DETAIL, ACT_RECALC, ACT_ADJUST);
    /** 未封账且未确认行可用动作 (多一个代确认) */
    public static final List<String> ACTS_OPEN_UNCONFIRMED =
            List.of(ACT_DETAIL, ACT_RECALC, ACT_ADJUST, ACT_CONFIRM);
    /** 已封账行仅详情 (封账/解封在组月份表头, 写动作全部被锁) */
    public static final List<String> ACTS_SEALED = List.of(ACT_DETAIL);

    /** 月度确认通知短窗幂等 (同月同动作在该秒数内重复触发 = 返回 0 不再发) */
    public static final int NOTIFY_IDEMPOTENT_SECONDS = 300;
    /** 幂等登记键·整月全量 (年 × 月 × 模板 key; 不传名单时沿用刀 B 键形, 向后兼容) */
    public static final String NOTIFY_IDEMPOTENT_KEY = "%d-%d-%s";
    /** 幂等登记键·按人批 (年 × 月 × 模板 key × 名单指纹; 同月不同批次互不吞, 同批重复仍被短窗挡住) */
    public static final String NOTIFY_IDEMPOTENT_KEY_BATCH = "%d-%d-%s-%s";
    /** 组收窄指纹前缀 (V292: 组群发与整月全量/其它组互不吞, 键与日志可读) */
    public static final String NOTIFY_IDEMPOTENT_GROUP = "G%d";
    /** 按人批名单指纹分隔符 (员工 id 去重排序后英文逗号拼接, 键与日志可读) */
    public static final String NOTIFY_IDEMPOTENT_ID_SEP = ",";
    public static final String LOG_NOTIFY_IDEMPOTENT =
            "月度确认通知: {}-{} 模板 {} 在短窗内重复触发, 幂等跳过 (上次投递于 {})";

    /** 组封账态 → 行可用动作 (未封账按确认态带 confirm; 已封账仅详情) */
    public static List<String> actionsOf(boolean sealed, Integer confirmStatus) {
        if (sealed) {
            return ACTS_SEALED;
        }
        return confirmStatus != null && confirmStatus == 1 ? ACTS_OPEN : ACTS_OPEN_UNCONFIRMED;
    }

    private AttendanceArchiveConstants() {
    }
}
