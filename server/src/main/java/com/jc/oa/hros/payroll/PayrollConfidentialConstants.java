package com.jc.oa.hros.payroll;

/**
 * 保密区薪酬区常量 (V333, 2026-12-21): 区码值/部门名/菜单与专属权限点/导出前缀单源。
 * 拆出 PayrollConstants 避免其超 300 行 Checkstyle 文件长上限 (Constants 词面扫描同口径)。
 */
public final class PayrollConfidentialConstants {

    // ==== 薪酬区 (保密区薪酬管理, 2026-12-21) ====

    /** 薪酬区码值: 管理区 (普通薪酬) / 保密区 (镇江保密区) / 基地薪酬 (按 base_id 三层隔离) */
    public static final int ZONE_NORMAL = 0;
    public static final int ZONE_CONFIDENTIAL = 1;
    public static final int ZONE_BASE = 2;
    /** 保密区根部门名 (按组织架构部门名精确匹配, 含全部下级子部门) */
    public static final String CONFIDENTIAL_DEPT_NAME = "镇江保密区";
    /** 保密区菜单/路由键 */
    public static final String CONFIDENTIAL_MENU_KEY = "payroll-confidential";
    /** 保密区只读查看点 (保密区接口全路径守卫) */
    public static final String CONFIDENTIAL_VIEW_POINT = "payrollConf.view";
    /** 保密区页签显隐点 (一级 5 + 二级 10; 与普通 payroll.nav.* 各自独立) */
    public static final String CONF_NAV_CONFIG_POINT = "payrollConf.nav.config";
    public static final String CONF_NAV_MONTHLY_POINT = "payrollConf.nav.monthly";
    public static final String CONF_NAV_SLIP_POINT = "payrollConf.nav.slip";
    public static final String CONF_NAV_REPORT_POINT = "payrollConf.nav.report";
    public static final String CONF_NAV_OPLOG_POINT = "payrollConf.nav.oplog";
    public static final String CONF_NAV_CONFIG_ITEMS_POINT = "payrollConf.nav.config.items";
    public static final String CONF_NAV_CONFIG_TEMPLATES_POINT = "payrollConf.nav.config.templates";
    public static final String CONF_NAV_CONFIG_SETTINGS_POINT = "payrollConf.nav.config.settings";
    public static final String CONF_NAV_CONFIG_ARCHIVES_POINT = "payrollConf.nav.config.archives";
    public static final String CONF_NAV_MONTHLY_MONTHLY_POINT = "payrollConf.nav.monthly.monthly";
    public static final String CONF_NAV_MONTHLY_PAY_POINT = "payrollConf.nav.monthly.pay";
    public static final String CONF_NAV_MONTHLY_SETTLEMENTS_POINT = "payrollConf.nav.monthly.settlements";
    public static final String CONF_NAV_SLIP_BATCHES_POINT = "payrollConf.nav.slip.batches";
    public static final String CONF_NAV_SLIP_FEEDBACKS_POINT = "payrollConf.nav.slip.feedbacks";
    public static final String CONF_NAV_SLIP_STATS_POINT = "payrollConf.nav.slip.stats";
    /** 保密区写权限点 (与普通 payroll.* 各自独立; 默认只授 hr) */
    public static final String CONF_ITEM_EDIT_POINT = "payrollConf.item.edit";
    public static final String CONF_TEMPLATE_EDIT_POINT = "payrollConf.template.edit";
    public static final String CONF_GROUP_EDIT_POINT = "payrollConf.group.edit";
    public static final String CONF_MONTHLY_EDIT_POINT = "payrollConf.monthly.edit";
    public static final String CONF_ARCHIVE_EDIT_POINT = "payrollConf.archive.edit";
    public static final String CONF_SETTLEMENT_EDIT_POINT = "payrollConf.settlement.edit";
    public static final String CONF_PAY_EDIT_POINT = "payrollConf.pay.edit";
    public static final String CONF_SLIP_EDIT_POINT = "payrollConf.slip.edit";
    public static final String CONF_REPORT_EXPORT_POINT = "payrollConf.report.export";
    /** 保密区导出文件名/页眉前缀 */
    public static final String CONFIDENTIAL_EXPORT_PREFIX = "保密区";
    /** 保密区菜单标题 */
    public static final String CONFIDENTIAL_MENU_TITLE = "保密区薪酬管理";

    private PayrollConfidentialConstants() {
    }
}
