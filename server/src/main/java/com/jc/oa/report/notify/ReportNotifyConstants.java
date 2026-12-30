package com.jc.oa.report.notify;

/**
 * 工作汇报通知词面单点 (模板 key / 变量名 / 变量标签与示例)。
 * 正文在库 (sys_msg_template, V203), 契约在 {@link ReportNotifyTemplateSource} ——
 * 变量集合必须与 V203 两模板的 variables 逐字相同 (标题+正文占位符集合 = 声明集合)。
 */
public final class ReportNotifyConstants {

    /** 每日填写提醒 (周期开始 → 未交者; site + push) */
    public static final String TPL_REMIND = "report_remind";
    /** 收到工作汇报 (提交 → 汇报对象; 仅 site) */
    public static final String TPL_SUBMITTED = "report_submitted";

    /** 变量: 周期归属日文案 (yyyy-MM-dd) */
    public static final String VAR_PERIOD_TEXT = "periodText";
    /** 变量: 提交人显示名 */
    public static final String VAR_REPORTER_NAME = "reporterName";

    /** 变量标签: 周期 */
    public static final String LABEL_PERIOD_TEXT = "周期归属日";
    /** 变量标签: 提交人 */
    public static final String LABEL_REPORTER_NAME = "提交人";
    /** 变量示例: 周期 */
    public static final String SAMPLE_PERIOD_TEXT = "2026-11-03";
    /** 变量示例: 提交人 */
    public static final String SAMPLE_REPORTER_NAME = "张三";

    private ReportNotifyConstants() {
    }
}
