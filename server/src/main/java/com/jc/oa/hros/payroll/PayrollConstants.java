package com.jc.oa.hros.payroll;

import java.math.BigDecimal;
import java.util.List;

/**
 * 薪酬域常量 (读键 / 写权限点 / 值域闸值 / 算薪口径), 收编散落字面量 (红线 C21)。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 */
public final class PayrollConstants {

    // ==== 读键 (GET /api/payroll/* 响应壳 @PolicyKey 引用) ====
    public static final String KEY_ITEMS = "payrollItems";
    public static final String KEY_TEMPLATES = "payrollTemplates";
    public static final String KEY_TEMPLATE_OPTIONS = "payrollTemplateOptions";
    public static final String KEY_TEMPLATE = "payrollTemplate";
    public static final String KEY_GROUP_OPTIONS = "payrollGroupOptions";
    public static final String KEY_GROUP = "payrollGroup";
    public static final String KEY_MEMBERS = "payrollMembers";
    /** 按员工反查所属薪资组读键 (GET /api/payroll/group-of-employee; 未挂组 found=false) */
    public static final String KEY_GROUP_OF_EMPLOYEE = "payrollGroupOfEmployee";
    /** 月度计薪单分页读键 (GET /api/payroll/monthlies; 第二刀) */
    public static final String KEY_MONTHLIES = "payrollMonthlies";
    /** 单张月度计薪单详情读键 (GET /api/payroll/monthly; 第二刀) */
    public static final String KEY_MONTHLY = "payrollMonthly";
    /** 整表网格 + 行级编辑留痕两读键 (GET /api/payroll/monthly-grid 与 /monthly-edit-log; C-2 贴片刀) */
    public static final String KEY_MONTHLY_GRID = "payrollMonthlyGrid";
    public static final String KEY_MONTHLY_EDIT_LOG = "payrollMonthlyEditLog";
    /** 门户自助「我的工资条」列表读键 (GET /api/payroll/self/monthly; 收尾刀, 身份闸在会话反查) */
    public static final String KEY_SELF_MONTHLY = "payrollSelfMonthly";
    /** 薪酬操作记录分页读键 (GET /api/payroll/op-logs; V150) */
    public static final String KEY_OP_LOGS = "payrollOpLogs";
    /** 薪资档案分页读键 (GET /api/payroll/archives; 刀2 V151) */
    public static final String KEY_ARCHIVES = "payrollArchives";
    /** 薪资档案基准值表格读键 (GET /api/payroll/archive-grid; 2026-11-27 基准表格刀) */
    public static final String KEY_ARCHIVE_GRID = "payrollArchiveGrid";
    /** 单员工档案详情读键 (GET /api/payroll/archive?employeeId; V151) */
    public static final String KEY_ARCHIVE = "payrollArchive";
    /** 离职结算分页读键 (GET /api/payroll/settlements; V151) */
    public static final String KEY_SETTLEMENTS = "payrollSettlements";
    /** 月表统计头读键 (GET /api/payroll/monthly-statistics; 刀5 V154) */
    public static final String KEY_MONTHLY_STATS = "payrollMonthlyStats";
    /** 月结事前预警读键 (GET /api/payroll/settle-warnings; V239 刀A-2, SAL-1120/1113 同款查询) */
    public static final String KEY_SETTLE_WARN = "payrollSettleWarn";

    // ==== 日报结算 (V287; 与 report 域 ReportConstants 双源校验见 PayrollDailySettleParityTest) ====

    /** 起算月配置键 (sys_config report.settle_start_month; 早于该月不扣不警告, D14) */
    public static final String SETTLE_START_KEY = "report.settle_start_month";
    /** 起算月缺配置/脏值回落 (9999-12 = 视同未起算; V287 已种真值) */
    public static final String SETTLE_START_DEFAULT = "9999-12";
    /** report_settle_month.status 已确认码值 (0 未确认 / 1 已确认; 码值只读契约) */
    public static final int SETTLE_STATUS_CONFIRMED = 1;
    /** 已确认状态参数名 (PayrollDailySettleRefMapper @Param) */
    public static final String PARAM_CONFIRMED_STATUS = "confirmedStatus";
    /** 结算年/月参数名 (PayrollDailySettleRefMapper @Param) */
    public static final String PARAM_STAT_YEAR = "statYear";
    public static final String PARAM_STAT_MONTH = "statMonth";
    /** 组 id / 考勤组 id / 工资条批已发送态参数名 (整组封账联动投影 @Param) */
    public static final String PARAM_GROUP_ID = "groupId";
    public static final String PARAM_ATT_GROUP_ID = "attGroupId";
    public static final String PARAM_SENT_STATUS = "sentStatus";
    /** sys_config 取值参数名 (PayrollSysConfigRefMapper @Param) */
    public static final String PARAM_CONFIG_KEY = "key";

    /** 公积金项目名关键词 (1a 刀 V248 台账聚合险类判定: 账户口径无枚举位, 命名即分类) */
    public static final String FUND_ITEM_KEYWORD = "公积金";

    /** 台账险类 (1a 刀 V248 聚合落账用; 与 social 域 SocialFundKindEnum 同值域, 跨域 import 纪律禁直引) */
    public static final int FUND_KIND_SOCIAL = 1;
    /** 台账险类 = 公积金 */
    public static final int FUND_KIND_FUND = 2;

    // ==== 写权限点 (@RequiresPoint 引用; 一期仅 admin 基线持有, PointGate admin 恒通) ====
    public static final String ITEM_EDIT_POINT = "payroll.item.edit";
    public static final String TEMPLATE_EDIT_POINT = "payroll.template.edit";
    public static final String GROUP_EDIT_POINT = "payroll.group.edit";
    /** 月度计薪单写点 (生成/计算/确认/取消确认/改值 五写端点共用; 第二刀) */
    public static final String MONTHLY_EDIT_POINT = "payroll.monthly.edit";
    /** 薪资档案写点 (定薪/调薪/删版本 共用; V151) */
    public static final String ARCHIVE_EDIT_POINT = "payroll.archive.edit";
    /** 离职结算写点 (登记/编辑/删除; V151) */
    public static final String SETTLEMENT_EDIT_POINT = "payroll.settlement.edit";

    // ==== 导航显隐点 (薪酬菜单重组 刀3 切片3; 纯前端显隐, 无读键无写端点 = permission-policy 零格) ====
    // 一级签 5 点 (payroll 页 5 个一级页签)
    public static final String NAV_CONFIG_POINT = "payroll.nav.config";
    public static final String NAV_MONTHLY_POINT = "payroll.nav.monthly";
    public static final String NAV_SLIP_POINT = "payroll.nav.slip";
    public static final String NAV_REPORT_POINT = "payroll.nav.report";
    public static final String NAV_OPLOG_POINT = "payroll.nav.oplog";
    // 二级签 10 点 (一级签下二级页签; config 4 / monthly 3 / slip 3)
    public static final String NAV_CONFIG_ITEMS_POINT = "payroll.nav.config.items";
    public static final String NAV_CONFIG_TEMPLATES_POINT = "payroll.nav.config.templates";
    public static final String NAV_CONFIG_SETTINGS_POINT = "payroll.nav.config.settings";
    public static final String NAV_CONFIG_ARCHIVES_POINT = "payroll.nav.config.archives";
    public static final String NAV_MONTHLY_MONTHLY_POINT = "payroll.nav.monthly.monthly";
    public static final String NAV_MONTHLY_PAY_POINT = "payroll.nav.monthly.pay";
    public static final String NAV_MONTHLY_SETTLEMENTS_POINT = "payroll.nav.monthly.settlements";
    public static final String NAV_SLIP_BATCHES_POINT = "payroll.nav.slip.batches";
    public static final String NAV_SLIP_FEEDBACKS_POINT = "payroll.nav.slip.feedbacks";
    public static final String NAV_SLIP_STATS_POINT = "payroll.nav.slip.stats";

    // ==== 值域闸值 ====

    /** 项目排序值域 (DB CHECK 双钉; 越界 SAL-1006, 同渠道 0~9999 口径) */
    public static final int SORT_MIN = 0;
    public static final int SORT_MAX = 9999;

    /** 发薪日 / 计薪周期月号值域 1~31 (DB CHECK 双钉; 越界 SAL-1023; 周期允许跨月口径不校验大小) */
    public static final int PERIOD_DAY_MIN = 1;
    public static final int PERIOD_DAY_MAX = 31;

    /** 离职员工状态 (work_status=4, hros_employee; 按部门圈定展开剔除 —— 口径同考勤 EMPLOYEE_STATUS_LEFT) */
    public static final int EMPLOYEE_STATUS_LEFT = 4;

    /** 待离职员工状态 (work_status=3, hros_employee; 离职单未确认 —— V284 离职折算记 0 + 警告) */
    public static final int EMPLOYEE_STATUS_PRE_LEAVE = 3;

    /** 工资项目 JSONB 包含筛 SQL 尾巴 (模板引用守卫用; 照招聘 TALENTPOOL_TAGS_CONTAINS_SQL 口径参数化) */
    public static final String ITEM_IDS_CONTAINS_SQL = "item_ids @> {0}::jsonb";

    // ==== 计薪单闸值 (第二刀) ====

    /** 计薪年值域 (V118 DB CHECK 双钉; 越界走请求 @Min/@Max 契约闸) */
    public static final int STAT_YEAR_MIN = 1970;
    public static final int STAT_YEAR_MAX = 2100;

    /** 金额上限 (NUMERIC(12,2) 列宽口径; 项目配置值与人工改值共用, 越界 SAL-1007/1047) */
    public static final BigDecimal AMOUNT_MAX = new BigDecimal("99999999.99");

    /** 金额统一标度 (分位; 全部引擎出口 BigDecimal setScale 单点) */
    public static final int MONEY_SCALE = 2;

    // ==== 操作记录 detail 文案模板 (String.format 单源, 红线 21e: 拼接收编模板) ====

    /** 模板列数摘要 (模板新增/编辑) */
    public static final String OP_DETAIL_ITEM_COUNT = "列定义 %d 项";
    /** 参保按方案批量调基人数摘要 (V227) */
    public static final String OP_DETAIL_ADJUST_COUNT = "调基 %d 人";
    /** 计薪期间摘要 (生成/计算/确认/取消确认) */
    public static final String OP_DETAIL_PERIOD = "%d年%d月";
    public static final String OP_DETAIL_BONUS_YEAR = "%d年度";
    public static final String RATE_PERCENT_TEXT = "%s%%";
    /** 计薪期间 + 人数摘要 */
    public static final String OP_DETAIL_PERIOD_PEOPLE = "%d年%d月 %d 人";
    /** 生效日摘要 (档案版本定薪/调薪/删版本) */
    public static final String OP_DETAIL_ENABLE_DATE = "生效日 %s";
    /** 员工已删占位词 (结算行拼列; 员工投影查无) */
    public static final String EMPLOYEE_DELETED_TEXT = "已删除员工";
    /** 报告域组名缺失占位词 (V291 合组刀: 配置未绑/考勤组已删) */
    public static final String GROUP_DELETED_TEXT = "已删考勤组";
    public static final String DEPT_DELETED_TEXT = "已删部门";
    public static final String DEPT_UNASSIGNED_TEXT = "未分配部门";
    public static final String REPORT_EXPORT_POINT = "payroll.report.export";
    /** 档案生效年过滤片段 (.apply 占位写法, 防注入) */
    public static final String ARCHIVE_YEAR_FILTER = "date_part('year', enable_date) = {0}";
    /** 津补贴全员适用词面 (岗位引用为空的行拼列) */
    public static final String ALLOWANCE_ALL_POSITIONS = "全员适用";

    // ==== 专项附加扣除导入拒因模板 (String.format 单源, 红线 21e) ====

    /** 错行前缀 (行号 + 拒因) */
    public static final String IMPORT_FAIL_LINE = "第%d行 %s";
    /** 超三条截断尾巴 */
    public static final String IMPORT_FAIL_MORE = " 等 %d 处";
    /** 员工姓名匹配失败拒因 */
    public static final String IMPORT_FAIL_EMPLOYEE = "员工「%s」不存在或重名";
    /** 扣除项词面不识别拒因 */
    public static final String IMPORT_FAIL_ITEM = "扣除项「%s」不识别";
    /** 月额不合法拒因 */
    public static final String IMPORT_FAIL_AMOUNT = "月度扣除额「%s」不合法";
    /** 错行拒因连接符 */
    public static final String IMPORT_FAIL_JOIN = "；";
    /** 操作记录对象名: 专项附加扣除导入批 */
    public static final String OP_TARGET_SPECIAL_IMPORT = "专项附加扣除导入";

    // ==== 月表 CSV 导出词面 (表头族; CSV 原语/拼装走 common.sheet.CsvUtils, 不再本地私设) ====
    /** 导出首列列名 */
    public static final String CSV_EMPLOYEE_HEADER = "员工";
    /** 基准表格导出员工标识列列名 (员工 id) */
    public static final String CSV_EMPLOYEE_ID_HEADER = "员工ID";
    /** 导出统计列列名 (三合计 + 考勤口径) */
    public static final String CSV_GROSS_HEADER = "应发合计";
    public static final String CSV_TAX_HEADER = "个税";
    public static final String CSV_NET_HEADER = "实发合计";
    /** 三报表 CSV 表头 (月度汇总/年度个税/部门人力成本; 统计列词面引上方单源, PMD 防重字面) */
    public static final List<String> REPORT_MONTHLY_CSV_HEADER =
            List.of("薪资组", "人数", CSV_GROSS_HEADER, "个税合计", CSV_NET_HEADER);
    public static final List<String> REPORT_TAX_CSV_HEADER =
            List.of("员工", "计薪月数", CSV_GROSS_HEADER, "个税合计", CSV_NET_HEADER);
    public static final List<String> REPORT_DEPT_CSV_HEADER =
            List.of("部门", "人数", CSV_GROSS_HEADER, "社保单位成本");
    /** 考勤未确认标注词 (月表读面 attUnconfirmed 词) */
    public static final String ATT_UNCONFIRMED_TEXT = "考勤未确认";

    // ==== 银行代发 CSV 词面 (刀6) ====

    /** 代发列名: 银行 / 卡号 / 开户行 */
    public static final String PAY_CSV_BANK_HEADER = "银行";
    public static final String PAY_CSV_CARD_HEADER = "卡号";
    public static final String PAY_CSV_BANK_BRANCH_HEADER = "开户行";

    // ==== 年终奖 (刀7) ====

    public static final String KEY_SLIP_BATCHES = "payrollSlipBatches";
    public static final String KEY_SLIP_BATCH = "payrollSlipBatch";
    public static final String KEY_SLIP_FEEDBACKS = "payrollSlipFeedbacks";
    public static final String KEY_SLIP_STATS = "payrollSlipStats";
    public static final String KEY_SELF_SLIPS = "payrollSelfSlips";
    public static final String KEY_REPORT_MONTHLY = "payrollReportMonthly";
    public static final String KEY_REPORT_TAX = "payrollReportTax";
    public static final String KEY_REPORT_DEPT = "payrollReportDept";
    public static final String KEY_REPORT_STATS = "payrollReportStats";
    public static final String SLIP_EDIT_POINT = "payroll.slip.edit";
    public static final String SLIP_SELF_POINT = "payroll.slip.self";
    /** 工资条批默认名模板 (「{y}年{m}月工资条」; 2026-11 A 刀加年份防跨年撞名, 同月重批由后端唯一性拦) */
    public static final String SLIP_BATCH_NAME_TEMPLATE = "%d年%d月工资条";
    public static final String HANDLED_FILTER_TRUE = "1";
    public static final String OP_DETAIL_SLIP_SENT = "送达 %d 人";
    public static final String OP_DETAIL_SLIP_HANDLED = "异议行 %d 标记已处理";
    public static final String ADJUST_EXT_EMPLOYEE_ID = "employeeId";
    public static final String ADJUST_EXT_ENABLE_DATE = "enableDate";
    public static final String ADJUST_EXT_ITEMS = "items";
    public static final String ADJUST_EXT_SOURCE = "source";
    public static final String ADJUST_EXT_REASON = "reason";
    public static final String ADJUST_EXT_REMARK = "remark";
    public static final String PAY_EXT_BATCH_ID = "batchId";
    public static final String OP_DETAIL_ADJUST_APPLY = "调薪审批单 %d";
    public static final String PAY_BATCH_MISSING_TEXT = "发放审批批行缺失: %d";
    public static final String PAY_BATCH_MISSING_WARN = "发放驳回批行缺失: batchId={}";
    /** 发放批读键 (GET /api/payroll/pay-batches; 刀6 V155) */
    public static final String KEY_PAY_BATCHES = "payrollPayBatches";
    /** 发放批详情读键 (GET /api/payroll/pay-batch; V155) */
    public static final String KEY_PAY_BATCH = "payrollPayBatch";
    /** 发放写点 (建批/直发/删除/银行代发导出 共用; V155) */
    public static final String PAY_EDIT_POINT = "payroll.pay.edit";
    /** 发放批默认名模板 (「{y}年{m}月工资发放」; 2026-11 A 刀加年份防跨年撞名, 同月重批由 SAL-1083 拦) */
    public static final String PAY_BATCH_NAME_TEMPLATE = "%d年%d月工资发放";
    /** 单人改值摘要 (项目名 × 金额) */
    public static final String OP_DETAIL_EDIT_VALUE = "%s · %s";
    /** 单人改值摘要带变更轨迹 (项目名 旧值→新值; C-2 贴片刀, 月度单 editValue/revert 专用) */
    public static final String OP_DETAIL_EDIT_VALUE_TRACK = "%s：%s→%s";
    /** 行级留痕恢复原因 (用户点恢复) */
    public static final String EDIT_REVERT_REASON_RESTORE = "手动恢复";
    /** 行级留痕冲销原因 (重算触发, 定案 14 事实源变化自动冲销) */
    public static final String EDIT_REVERT_REASON_RECALC = "重算冲销";
    // v7 三参数设置留痕词 (OP_DETAIL_OT_WAGE/SICK_PERCENT/SENIORITY/PARAM_JOIN) 随 B 刀配置下沉退役:
    // 参数改动改在薪资项目上, 留痕走项目模块 op_log

    // ==== 算薪口径数值参数已迁 PayrollProps (oa.payroll.*, 2026-11 配置化刀; 税率级距仍在 V150 种子表) ====

    // ==== 任务域事实投影参数名 (D 刀 V234, PayrollTaskRefMapper @Param 收编; 词面同 base BaseConstants 自持) ====

    /** 结算月份 yyyy-MM */
    public static final String PARAM_YM = "ym";
    /** 员工 id (mapper @Param 名) */
    public static final String PARAM_EMPLOYEE_ID = "employeeId";
    /** 日报窗口起 */
    public static final String PARAM_MONTH_START = "monthStart";
    /** 日报窗口止 */
    public static final String PARAM_MONTH_END = "monthEnd";
    /** 点结候选任务窗口止 (开区间, 下月 1 号零点) */
    public static final String PARAM_MONTH_END_EXCLUSIVE = "monthEndExclusive";
    /** 绑定项目内部序号 */
    public static final String PARAM_PROJECT_ID = "projectId";
    /** 绑定项目编号 */
    public static final String PARAM_PROJECT_CODE = "projectCode";

    private PayrollConstants() {
    }

    /** 删除类操作 Swagger 描述 (规则五处删除口复用) */
    public static final String PAY_RULE_DELETE_DESC = "逻辑删";
}
