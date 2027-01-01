package com.jc.oa.hros.payroll;

/**
 * 月度计薪单 Excel 导出词面 (26 列月度计薪单模板 + 考勤闸, 2026-12-01 导出重构):
 * 从 PayrollConstants 另立保 300 行线 (PayrollEngineConstants 拆分先例; 红线 C21 定义文件本体)。
 */
public final class PayrollMonthlyExportConstants {

    // ==== 月度计薪单 Excel 导出词面 (26 列月度计薪单模板 + 考勤闸, 2026-12-01 导出重构) ====

    /** 导出标题模板: {计薪年}年{计薪月}月 月度计薪单 · {组名} */
    public static final String EXPORT_TITLE_TEMPLATE = "%d年%d月 月度计薪单 · %s";
    /** 工作表名 */
    public static final String EXPORT_SHEET_NAME = "月度计薪单";
    /** 全表字体 */
    public static final String EXPORT_FONT_NAME = "宋体";
    /** 金额单元格数字格式 */
    public static final String EXPORT_MONEY_FORMAT = "0.00";
    /** 标题行高 (twips, 20 twips = 1pt; 22.5pt); 组头/数据行沿用默认 15pt */
    public static final int EXPORT_ROW_HEIGHT_TITLE_TWIPS = 450;
    /** 列名表头行高 (twips; 60pt = 4 倍数据行高, 容纳多行折行表头) */
    public static final int EXPORT_ROW_HEIGHT_HEAD_TWIPS = 1200;
    /** 两级表头组头文案 (行2) */
    public static final String EXPORT_GROUP_INCOME = "工资收入";
    public static final String EXPORT_GROUP_OTHER = "其他事项";
    public static final String EXPORT_GROUP_DEDUCTION = "扣除项目";
    /** 26 列表头 (A 姓名 / B 账号 / C 考勤天数; D~Z 金额列) */
    public static final String EXPORT_HEAD_NAME = "姓名";
    public static final String EXPORT_HEAD_ACCOUNT = "账号（系统登录名）";
    public static final String EXPORT_HEAD_ATTEND = "考勤天数（月报实出勤）";
    public static final String EXPORT_HEAD_BASE = "基本工资";
    public static final String EXPORT_HEAD_POSITION = "岗位津贴";
    public static final String EXPORT_HEAD_HOUSE = "房补";
    public static final String EXPORT_HEAD_FULL_ATTEND = "全勤奖";
    public static final String EXPORT_HEAD_PROJECT_BONUS = "项目提成";
    public static final String EXPORT_HEAD_SENIORITY = "工龄工资";
    public static final String EXPORT_HEAD_PERF = "考核绩效";
    public static final String EXPORT_HEAD_PERF_BONUS = "绩效奖励";
    public static final String EXPORT_HEAD_OVERTIME = "加班补助";
    public static final String EXPORT_HEAD_PART_TIME = "兼职费";
    public static final String EXPORT_HEAD_TEAM_BONUS = "团队策划补贴/项目奖励/证书补贴";
    public static final String EXPORT_HEAD_PERSONAL_LEAVE = "事假扣除";
    public static final String EXPORT_HEAD_SICK_LEAVE = "病假扣除";
    public static final String EXPORT_HEAD_DAILY_DEDUCT = "日报、迟到、未打卡扣款";
    public static final String EXPORT_HEAD_GROSS = "应发工资";
    public static final String EXPORT_HEAD_PENSION = "养老";
    public static final String EXPORT_HEAD_MEDICAL = "医疗";
    public static final String EXPORT_HEAD_UNEMPLOYMENT = "失业";
    public static final String EXPORT_HEAD_MAJOR_MEDICAL = "大病";
    public static final String EXPORT_HEAD_FUND = "公积金";
    public static final String EXPORT_HEAD_INSURANCE = "个人保险承担扣除合计";
    public static final String EXPORT_HEAD_TAX = "个人所得税";
    public static final String EXPORT_HEAD_NET = "实发工资";
    /** V 列候选项目名第二项 (大病列兼容「补充医疗」命名) */
    public static final String EXPORT_ITEM_SUPPLEMENT_MEDICAL = "补充医疗";
    /** N 列候选项目名 (团队策划补贴/项目奖励/证书补贴 同槽异名, 另含完整长名 EXPORT_HEAD_TEAM_BONUS) */
    public static final String EXPORT_ITEM_TEAM_PLANNING = "团队策划补贴";
    public static final String EXPORT_ITEM_PROJECT_REWARD = "项目奖励";
    public static final String EXPORT_ITEM_CERT_BONUS = "证书补贴";
    /** Q 列候选项目名 (日报扣款 / 全勤奖扣除 同槽异名, 并存时合计; 旧名「日报及迟到早退扣款」兼容未改名区) */
    public static final String EXPORT_ITEM_DAILY_REPORT = "日报扣款";
    public static final String EXPORT_ITEM_FULL_ATTEND_DEDUCT = "全勤奖扣除";
    public static final String EXPORT_ITEM_LATE_EARLY_LEGACY = "日报及迟到早退扣款";
    /** 月报 confirm_status 已确认码值 (0 未确认 / 1 已确认) */
    public static final int EXPORT_ATT_CONFIRMED = 1;
    /** 考勤未确认点名名单连接符 */
    public static final String EXPORT_ATT_JOIN = "、";
    /** 点名名单最多列几个姓名 (超出截断) */
    public static final int EXPORT_ATT_NAMES_MAX = 50;
    /** 点名名单超长截断模板 (前 N 名 + 总人数) */
    public static final String EXPORT_ATT_NAMES_TRUNC = "%s…（共%d人）";
    /** G 全勤奖表头底色 */
    public static final String EXPORT_FILL_FULL_ATTEND = "8CDDFA";
    /** S~W 保险表头底色 */
    public static final String EXPORT_FILL_INSURANCE = "92D050";

    private PayrollMonthlyExportConstants() {
    }
}
