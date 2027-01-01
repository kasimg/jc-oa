package com.jc.oa.report;

/**
 * 工作汇报域共享常量 (读键 / 权限点 / 周期配置 / 日报结算 / 长度闸 / 上限 / 扫描 / 视图码 /
 * JSONB 键名 / mapper 参数名 / 日志文案)。
 *
 * <p>权限面: 读键 {@code report} (GET /api/work-report 过 ReadGate) 与日报结算读键
 * {@code reportSettle} (GET /api/report-settle); 写点四枚 {@code report.settle.*}
 * (挂 page:attend, 默认授 hr/admin, V288)。提交 / 保存默认汇报人两写端点不挂功能点 ——
 * 2026-11-03 拍板「全员填报」, 谁能交由当事人业务闸判 (只动自己的行), 照任务中心先例进
 * NO_GATE_PATHS + ArchUnit ALLOWLIST 双登记。</p>
 */
public final class ReportConstants {

    /** 域读键: GET /api/work-report (policy readAcl 键名同源) */
    public static final String READ_KEY = "report";

    /** 日报结算读键: GET /api/report-settle (policy readAcl 键名同源) */
    public static final String READ_KEY_SETTLE = "reportSettle";

    /** 日报结算功能点 (V288 sys_menu 挂 page:attend; 默认授 hr/admin) */
    public static final String POINT_SETTLE_VIEW = "report.settle.view";
    public static final String POINT_SETTLE_RECALC = "report.settle.recalc";
    public static final String POINT_SETTLE_CONFIRM = "report.settle.confirm";
    public static final String POINT_SETTLE_ADJUST = "report.settle.adjust";

    /** 周期边界配置键 (sys_config, HH:mm; 全公司统一口径 —— 统计必须全员同一把尺) */
    public static final String PERIOD_START_KEY = "report.period_start";
    /** 周期边界默认值 (缺行/脏值回落; V203 种子 09:30 已由 V287 改为 17:50) */
    public static final String DEFAULT_PERIOD_START = "17:50";
    /** 周期边界串长 (「HH:mm」= 5) */
    public static final int LEN_PERIOD_START = 5;

    /** 内容长度闸 (今日工作/明日计划/其他事项共用; JSONB 存储无列宽, 闸在代码) */
    public static final int TEXT_MAX = 2000;

    // 汇报对象/附件上限已迁 ReportProps (oa.report.*, 2026-11 配置化刀)
    /** 列表单次行数上限 (mine/received 全量拉取的护栏; 量级 = 个人行数, 慢了再做分页) */
    public static final int LIST_LIMIT = 500;

    /** 视图码 (GET /api/work-report?tab=; 缺省 = mine; 旧 stats 视图随 D21 下线) */
    public static final String TAB_MINE = "mine";
    public static final String TAB_RECEIVED = "received";
    public static final String TAB_TODAY = "today";
    /** 部门汇报 (被授权人按组织树本部门及以下可见) */
    public static final String TAB_DEPT = "dept";
    /** 全员汇报 (人力资源总监/admin 持点可见) */
    public static final String TAB_ALL = "all";

    /** 权限点 (act: 前缀只在目录/载体; 判定词面统一无前缀, 同 report.settle.* 口径) */
    public static final String POINT_VIEW_ALL = "report.viewAll";
    /** 部门汇报签展示与查询权限 (角色维护里与部门范围一起配置) */
    public static final String POINT_DEPT = "report.dept";
    public static final String POINT_WHITELIST = "report.whitelist";

    /** 管理面候选搜索上限 (按关键字取前 N 人) */
    public static final int CANDIDATE_LIMIT = 30;

    // ==== 日报结算 (V287) ====

    /** 起算月配置键 (sys_config, yyyy-MM; 早于该月的月份不结算/不拦/新列记 0, D14) */
    public static final String SETTLE_START_KEY = "report.settle_start_month";
    /** 起算月缺配置/脏值回落 (远未来 = 不结算; V287 已种真值) */
    public static final String SETTLE_START_DEFAULT = "9999-12";

    /** 按时线 (硬编码, D23): 截止日 HH:mm 前首交 = 按时 */
    public static final String ON_TIME_LINE = "09:30";
    /** 漏交线 = 窗口起点 (= report.period_start, V287 起 17:50); 提醒时点硬编码 09:00 */
    public static final String REMIND_LINE = "09:00";

    /** 迟交阶梯 (元): 第 1 次 / 第 2 次 / 第 3 次起每次 */
    public static final int LATE_AMOUNT_1 = 10;
    public static final int LATE_AMOUNT_2 = 30;
    public static final int LATE_AMOUNT_3 = 100;
    /** 漏交阶梯 (元): 第 1 次 / 第 2 次 / 第 3 次起每次 */
    public static final int MISS_AMOUNT_1 = 20;
    public static final int MISS_AMOUNT_2 = 50;
    public static final int MISS_AMOUNT_3 = 200;

    /** 窗口状态词面 (填报页状态行服务端单源) */
    public static final String WINDOW_ONGOING = "进行中";
    public static final String WINDOW_MAKEUP = "补交中";
    public static final String WINDOW_SUBMITTED = "已交";
    public static final String WINDOW_NONE = "非应交日";

    /** 向前找「窗口开着的那一篇」的天数上限 (状态行/提醒用; 超长连续假提前落非应交日) */
    public static final int WINDOW_LOOKBACK_DAYS = 62;
    /** 截止日向后扫描上限 (固定制超长连续整天假; 无常), 超出记待排班 */
    public static final int DEADLINE_SCAN_DAYS = 186;
    /** 日历事实按段装载的天数 (逐段缓存, 少查库) */
    public static final int SETTLE_CHUNK_DAYS = 45;

    /** 月度单「已确认锁定」状态码只读契约 (PayrollMonthlyStatusEnum.LOCKED; 双源校验测试钉) */
    public static final int PAYROLL_MONTHLY_LOCKED = 3;

    /** 结算文案模板 (String.format) */
    public static final String FMT_SETTLE_MONTH = "%d-%02d";
    public static final String FMT_DEADLINE_TEXT = "%s %s";
    public static final String FMT_SETTLE_BLOCK = "%s（%d 个窗口未判定）";
    public static final String FMT_SETTLE_LIST_JOIN = "、";
    public static final String FMT_SETTLE_MORE = "%s、等 %d 人";

    /** 确认回执文案 */
    public static final String SETTLE_CONFIRMED_TEXT = "日报结算已确认";
    public static final String SETTLE_NEED_ACK_TEXT = "重算后名单/数字有变化，请确认后再点一次确认";

    /** 单轮提醒上限 (积压时分轮消化, 不长时间占连接) */
    public static final int SCAN_LIMIT = 200;

    /** content JSONB 三键 (固定字段; 仿企微, 二期模板化再演进) */
    public static final String KEY_TODAY = "today";
    public static final String KEY_PLAN = "plan";
    public static final String KEY_OTHERS = "others";
    /** receivers/attachments JSONB 元数据键 */
    public static final String KEY_ID = "id";
    public static final String KEY_NAME = "name";
    public static final String KEY_SIZE = "size";
    public static final String KEY_TYPE = "type";
    public static final String KEY_PATH = "path";
    public static final String KEY_AT = "at";
    public static final String KEY_BY = "by";

    /** 全局节假日 dayType 值 (钉 attendance 域 AttendanceHolidayTypeEnum: 1休/2班; 防跨域 import) */
    public static final int HOLIDAY_REST = 1;
    public static final int HOLIDAY_WORK = 2;
    /** 工作日的最大星期序 (周一=1..周五=5; 周六 6/周日 7 缺省休, 节假日表可覆盖) */
    public static final int WORKDAY_MAX_DAY_OF_WEEK = 5;
    /** 提交率占位 (应交 0 = 无口径, 展示「—」) */
    public static final String RATE_NONE = "—";

    /** 提交率文案 (百分比取整) */
    public static final String FMT_RATE = "%.0f%%";
    /** 周期窗口文案模板 (「起 ~ 止」, 两段各 OaTime.MINUTE 形) */
    public static final String FMT_RANGE = "%s ~ %s";

    /** mapper 的 any(string_to_array(...)) CSV 分隔符 (id 列表不含逗号) */
    public static final String SEPARATOR_CSV = ",";

    /** mapper 参数名 (@Param 值常量化; 签名行在注解豁免窗外, 字面量门禁按新增拦) */
    public static final String PARAM_TAB = "tab";
    public static final String PARAM_MONTH = "month";
    public static final String PARAM_YEAR = "year";
    public static final String PARAM_USER_ID = "userId";
    public static final String PARAM_USER_IDS_CSV = "userIdsCsv";
    public static final String PARAM_START = "start";
    public static final String PARAM_END = "end";
    public static final String PARAM_LIMIT = "limit";
    public static final String PARAM_NOW = "now";
    public static final String PARAM_PERIOD = "period";
    public static final String PARAM_KEY = "key";
    public static final String PARAM_REPORT_ID = "reportId";
    public static final String PARAM_REMIND_ID = "remindId";
    public static final String PARAM_ATT_GROUP_ID = "attGroupId";
    public static final String PARAM_LOCKED_STATUS = "lockedStatus";
    public static final String PARAM_SETTLE_ID = "settleId";
    public static final String PARAM_ROW_ID = "rowId";
    public static final String PARAM_KEYWORD = "keyword";
    public static final String PARAM_PATTERN = "pattern";
    public static final String PARAM_EMPLOYEE_ID = "employeeId";

    /** 运行期日志 */
    public static final String LOG_REMIND_ROUND = "工作汇报提醒扫描: 发文 {} 条 (截止日未交 {} / 补台账 {})";

    private ReportConstants() {
    }
}
