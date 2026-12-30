package com.jc.oa.settle;

/**
 * 结算单导出 xlsx 常量 (三 sheet 名/表头/文件名/金额格式; POST /bill-export 专用,
 * 与 SettleConstants 分文件保 FileLength≤300)。
 */
public final class SettleBillExportConstants {

    /** sheet 名: 明细/汇总/付款历史 */
    public static final String EXPORT_SHEET_DETAIL = "明细";
    public static final String EXPORT_SHEET_SUMMARY = "汇总";
    public static final String EXPORT_SHEET_PAYMENT = "付款历史";
    /** 文件名 = 结算单导出_yyyy-MM-dd.xlsx */
    public static final String FMT_EXPORT_FILE = "结算单导出_%s.xlsx";
    /** 汇总合计行首格 */
    public static final String EXPORT_TOTAL = "合计";
    /** 金额列数值格式 (千分位两位小数) */
    public static final String EXPORT_MONEY_FORMAT = "#,##0.00";
    public static final String[] EXPORT_DETAIL_HEADERS = {
        "结算单号", "供应商", "打款公司", "付款月份", "结算周期", "状态",
        "应付金额（元）", "已付（元）", "待付（元）",
        "申请单号", "项目", "申请周期", "付款方式", "申请状态", "结算金额（元）", "发起人",
    };
    public static final String[] EXPORT_SUMMARY_HEADERS = {
        "供应商", "付款月份", "打款公司", "结算单数", "应付合计（元）", "已付合计（元）", "待付合计（元）",
    };
    public static final String[] EXPORT_PAYMENT_HEADERS = {
        "结算单号", "供应商", "打款公司", "付款月份", "状态",
        "应付金额（元）", "已付合计（元）", "待付（元）",
        "付款日期", "付款金额（元）", "操作人", "备注", "登记时间",
    };

    private SettleBillExportConstants() {
    }
}