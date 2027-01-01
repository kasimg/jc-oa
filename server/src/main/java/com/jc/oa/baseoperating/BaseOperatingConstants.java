package com.jc.oa.baseoperating;

import java.util.Set;

/**
 * 基地经营域常量（读键 / 6 组粗粒度功能权限 / 访问范围模式 / 员工在职口径）。
 */
public final class BaseOperatingConstants {

    /** 域读键: GET /api/base-operating/bases（当前账号可见且已启用基地经营核算的基地列表） */
    public static final String READ_KEY_BASES = "baseOperatingBases";
    /** 域读键: GET /api/base-operating/roster（所选基地绑定组织节点及下级部门在职人员实时花名册） */
    public static final String READ_KEY_ROSTER = "baseOperatingRoster";
    /** 域读键: GET /api/base-operating/user-scope（账号基地访问范围配置视图） */
    public static final String READ_KEY_USER_SCOPE = "baseOperatingUserScope";
    /** 域读键: 基地门户 16 项只读视图（ADR 0031） */
    public static final String READ_KEY_PORTAL_CONTEXT = "basePortalContext";
    public static final String READ_KEY_PORTAL_TASKS = "basePortalTasks";
    public static final String READ_KEY_PORTAL_ATTENDANCE_BOARD = "basePortalAttendanceBoard";
    public static final String READ_KEY_PORTAL_SCHEDULES = "basePortalSchedules";
    public static final String READ_KEY_PORTAL_ATTENDANCE_MONTHLY = "basePortalAttendanceMonthly";
    public static final String READ_KEY_PORTAL_APPROVAL_YIELD = "basePortalApprovalYield";
    public static final String READ_KEY_PORTAL_APPROVAL_TASKS = "basePortalApprovalTasks";
    public static final String READ_KEY_PORTAL_INTERNAL_SETTLE_REF = "basePortalInternalSettleRef";
    public static final String READ_KEY_PORTAL_PERF_LEDGER = "basePortalPerfLedger";
    public static final String READ_KEY_PORTAL_YIELD_MONTHLY = "basePortalYieldMonthly";
    public static final String READ_KEY_PORTAL_EMPLOYEE_HOME = "basePortalEmployeeHome";
    public static final String READ_KEY_PORTAL_DASHBOARD = "basePortalDashboard";
    public static final String READ_KEY_PORTAL_PERF_RULES = "basePortalPerfRules";
    public static final String READ_KEY_PORTAL_PAYROLL = "basePortalPayroll";
    public static final String READ_KEY_PORTAL_EXPENSES = "basePortalExpenses";
    public static final String READ_KEY_PORTAL_OPERATING_LEDGER = "basePortalOperatingLedger";

    /** 固定 10 项基地支出分类（门户不支持自定义分类） */
    public static final String SELF_OPERATED_PAYROLL_CATEGORY_NAME = "自营工资支出";
    public static final String REGULAR_PAYROLL_CATEGORY_NAME = "常规工资支出";
    public static final java.util.List<String> PORTAL_FIXED_EXPENSE_CATEGORIES = java.util.List.of(
            "自营工资支出", "常规工资支出", "社保费用", "人力服务费", "办公消耗品",
            "水电费", "房租", "其他", "税费", "技术服务费");
    /** 基地门户 Web 端自助打卡权限点（V491 覆盖 V263 限制重新开放） */
    public static final String POINT_ATTENDANCE_PUNCH_SELF = "attendance.punch.self";
    /** 基地经营隔离区编码（(zone=2, base_id) 硬隔离） */
    public static final int PORTAL_ZONE = 2;
    /** 基地门户角色编码：普通员工 / 任务负责人 / 基地负责人 / 总部兼管 */
    public static final String PORTAL_ROLE_EMPLOYEE = "employee";
    public static final String PORTAL_ROLE_TASK_LEADER = "task_leader";
    public static final String PORTAL_ROLE_BASE_MANAGER = "base_manager";
    public static final String PORTAL_ROLE_HQ_MULTI = "hq_multi";
    /** 域读键: 基地考勤（考勤组/详情/班次/排班/请假覆盖/计划/矩阵/调整留痕/月报/单人明细） */
    public static final String READ_KEY_ATT_GROUPS = "baseOperatingAttGroups";
    public static final String READ_KEY_ATT_GROUP = "baseOperatingAttGroup";
    public static final String READ_KEY_ATT_SHIFTS = "baseOperatingAttShifts";
    public static final String READ_KEY_ATT_SCHEDULES = "baseOperatingAttSchedules";
    public static final String READ_KEY_ATT_SCHEDULE_LEAVES = "baseOperatingAttScheduleLeaves";
    public static final String READ_KEY_ATT_SCHEDULE_PLANS = "baseOperatingAttSchedulePlans";
    public static final String READ_KEY_ATT_MATRIX = "baseOperatingAttMatrix";
    public static final String READ_KEY_ATT_DAILY_ADJUST_LOGS = "baseOperatingAttDailyAdjustLogs";
    public static final String READ_KEY_ATT_MONTHLIES = "baseOperatingAttMonthlies";
    public static final String READ_KEY_ATT_MONTHLY = "baseOperatingAttMonthly";
    /** 域读键: GET /api/base-operating/expense/categories（基地支出分类字典） */
    public static final String READ_KEY_EXPENSE_CATEGORIES = "baseOperatingExpenseCategories";
    /** 域读键: GET /api/base-operating/expense/list（单基地支出台账列表） */
    public static final String READ_KEY_EXPENSES = "baseOperatingExpenses";
    /** 域读键: GET /api/base-operating/expense/detail（单基地支出详情与留痕） */
    public static final String READ_KEY_EXPENSE_DETAIL = "baseOperatingExpenseDetail";
    /** 域读键: GET /api/base-operating/expense/ap-todo（财务 AP 基地支出付款待办） */
    public static final String READ_KEY_EXPENSE_AP_TODO = "baseOperatingExpenseApTodo";
    /** 域读键: GET /api/base-operating/tasks/list（基地经营任务列表） */
    public static final String READ_KEY_TASKS = "baseOperatingTasks";
    /** 域读键: GET /api/base-operating/tasks/options（新建/维护任务可选项） */
    public static final String READ_KEY_TASK_OPTIONS = "baseOperatingTaskOptions";
    /** 域读键: GET /api/base-operating/tasks/detail（任务详情/成员/版本化量结记录） */
    public static final String READ_KEY_TASK_DETAIL = "baseOperatingTaskDetail";
    /** 域读键: GET /api/base-operating/tasks/reconciliation（考勤与日报并排核对视图） */
    public static final String READ_KEY_TASK_RECON = "baseOperatingTaskRecon";
    /** 域读键: GET /api/base-operating/tasks/daily-logs（单格日报修改留痕） */
    public static final String READ_KEY_TASK_DAILY_LOGS = "baseOperatingTaskDailyLogs";
    /** 域读键: GET /api/base-operating/self-tasks（员工自助：本人基地经营任务与本人月度明细/量结） */
    public static final String READ_KEY_SELF_TASKS = "baseOperatingSelfTasks";
    /** 域读键: GET /api/base-operating/self-tasks/daily-logs（员工自助：本人单格日报修改/代改留痕） */
    public static final String READ_KEY_SELF_TASK_DAILY_LOGS = "baseOperatingSelfTaskDailyLogs";
    /** 域读键: GET /api/base-operating/internal-settlement/list（内部结算月单列表） */
    public static final String READ_KEY_INTERNAL_SETTLEMENTS = "baseOperatingInternalSettlements";
    /** 域读键: GET /api/base-operating/internal-settlement/options（内部结算可选项与挂载明细参考量） */
    public static final String READ_KEY_INTERNAL_SETTLE_OPTIONS = "baseOperatingInternalSettleOptions";
    /** 域读键: GET /api/base-operating/internal-settlement/detail（内部结算月单详情） */
    public static final String READ_KEY_INTERNAL_SETTLE_DETAIL = "baseOperatingInternalSettleDetail";
    /** 域读键: GET /api/base-operating/internal-settlement/logs（内部结算更正留痕） */
    public static final String READ_KEY_INTERNAL_SETTLE_LOGS = "baseOperatingInternalSettleLogs";
    /** 域读键: 基地薪酬（ticket 07） */
    public static final String READ_KEY_PAYROLL_ITEMS = "baseOperatingPayrollItems";
    public static final String READ_KEY_PAYROLL_TEMPLATES = "baseOperatingPayrollTemplates";
    public static final String READ_KEY_PAYROLL_TEMPLATE_OPTIONS = "baseOperatingPayrollTemplateOptions";
    public static final String READ_KEY_PAYROLL_TEMPLATE = "baseOperatingPayrollTemplate";
    public static final String READ_KEY_PAYROLL_GROUP_OPTIONS = "baseOperatingPayrollGroupOptions";
    public static final String READ_KEY_PAYROLL_ATT_GROUP_OPTIONS = "baseOperatingPayrollAttGroupOptions";
    public static final String READ_KEY_PAYROLL_GROUP = "baseOperatingPayrollGroup";
    public static final String READ_KEY_PAYROLL_ARCHIVES = "baseOperatingPayrollArchives";
    public static final String READ_KEY_PAYROLL_ARCHIVE_GRID = "baseOperatingPayrollArchiveGrid";
    public static final String READ_KEY_PAYROLL_ARCHIVE = "baseOperatingPayrollArchive";
    public static final String READ_KEY_PAYROLL_MONTHLIES = "baseOperatingPayrollMonthlies";
    public static final String READ_KEY_PAYROLL_MONTHLY = "baseOperatingPayrollMonthly";
    public static final String READ_KEY_PAYROLL_MONTHLY_GRID = "baseOperatingPayrollMonthlyGrid";
    public static final String READ_KEY_PAYROLL_MONTHLY_EDIT_LOG = "baseOperatingPayrollMonthlyEditLog";
    public static final String READ_KEY_PAYROLL_MONTHLY_STATS = "baseOperatingPayrollMonthlyStats";
    public static final String READ_KEY_PAYROLL_OP_LOGS = "baseOperatingPayrollOpLogs";
    /** 域读键: 基地项目绩效规则与快照 (ticket 08) */
    public static final String READ_KEY_PAYROLL_PERF_RULES = "baseOperatingPayrollPerfRules";
    public static final String READ_KEY_PAYROLL_PERF_RULE_LOGS = "baseOperatingPayrollPerfRuleLogs";
    public static final String READ_KEY_PAYROLL_PERF_SNAPSHOT = "baseOperatingPayrollPerfSnapshot";
    /** 域读键: 基地电子工资条批与工资发放批 (ticket 09) */
    public static final String READ_KEY_PAYROLL_SLIP_BATCHES = "baseOperatingPayrollSlipBatches";
    public static final String READ_KEY_PAYROLL_SLIP_BATCH = "baseOperatingPayrollSlipBatch";
    public static final String READ_KEY_PAYROLL_SLIP_CANDIDATES = "baseOperatingPayrollSlipCandidates";
    public static final String READ_KEY_PAYROLL_SLIP_FEEDBACKS = "baseOperatingPayrollSlipFeedbacks";
    public static final String READ_KEY_PAYROLL_SLIP_STATS = "baseOperatingPayrollSlipStats";
    public static final String READ_KEY_PAYROLL_PAY_BATCHES = "baseOperatingPayrollPayBatches";
    public static final String READ_KEY_PAYROLL_PAY_BATCH = "baseOperatingPayrollPayBatch";
    public static final String READ_KEY_PAYROLL_PAY_CANDIDATES = "baseOperatingPayrollPayCandidates";
    /** 域读键: GET /api/base-operating/adjustment/list（基地经营微调记录） */
    public static final String READ_KEY_ADJUSTMENTS = "baseOperatingAdjustments";
    /** 域读键: GET /api/base-operating/ledger（基地经营原始台账与分列汇总） */
    public static final String READ_KEY_LEDGER = "baseOperatingLedger";

    /** 基地经营台账来源类型与展示词 */
    public static final String LEDGER_TYPE_INTERNAL_SETTLE = "INTERNAL_SETTLE";
    public static final String LEDGER_TYPE_PAYROLL_SEALED = "PAYROLL_SEALED";
    public static final String LEDGER_TYPE_PAYROLL_PAY_BATCH = "PAYROLL_PAY_BATCH";
    public static final String LEDGER_TYPE_EXPENSE_PAYABLE = "EXPENSE_PAYABLE";
    public static final String LEDGER_TYPE_EXPENSE_FILING = "EXPENSE_FILING";
    public static final String LEDGER_TYPE_ADJUSTMENT = "ADJUSTMENT";
    public static final String LEDGER_TEXT_INTERNAL_SETTLE = "内部结算";
    public static final String LEDGER_TEXT_PAYROLL_SEALED = "薪酬封账";
    public static final String LEDGER_TEXT_PAYROLL_PAY_BATCH = "工资发放批";
    public static final String LEDGER_TEXT_EXPENSE_PAYABLE = "需付款支出";
    public static final String LEDGER_TEXT_EXPENSE_FILING = "仅备案支出";
    public static final String LEDGER_TEXT_ADJUSTMENT = "经营微调";
    public static final String LEDGER_STATUS_SEALED = "SEALED";
    public static final String LEDGER_STATUS_SEALED_TEXT = "已封账";
    public static final String LEDGER_STATUS_FILING = "FILING";
    public static final String LEDGER_STATUS_FILING_TEXT = "仅备案";
    public static final String LEDGER_STATUS_ADJUSTED = "ADJUSTED";
    public static final String LEDGER_STATUS_ADJUSTED_TEXT = "已入账";
    public static final String LEDGER_STATUS_VOIDED = "VOIDED";
    public static final String LEDGER_STATUS_VOIDED_TEXT = "已作废";

    /** 基地内部结算月单状态与动作常量 */
    public static final String INTERNAL_SETTLE_STATUS_UNSETTLED = "UNSETTLED";
    public static final String INTERNAL_SETTLE_STATUS_ZERO = "SETTLED_ZERO";
    public static final String INTERNAL_SETTLE_STATUS_SETTLED = "SETTLED";
    public static final String INTERNAL_SETTLE_TEXT_UNSETTLED = "未结算";
    public static final String INTERNAL_SETTLE_TEXT_ZERO = "已结算 0 元";
    public static final String INTERNAL_SETTLE_TEXT_SETTLED = "已结算";
    public static final String INTERNAL_SETTLE_ACTION_CREATE = "CREATE_LINE";
    public static final String INTERNAL_SETTLE_ACTION_UPDATE = "UPDATE_LINE";
    public static final String INTERNAL_SETTLE_ACTION_DELETE = "DELETE_LINE";
    public static final String INTERNAL_SETTLE_DEFAULT_CREATE_REASON = "录入内部结算明细";
    public static final String PARAM_SETTLEMENT_ID = "settlementId";
    public static final String PARAM_DETAIL_ID = "detailId";

    /** 基地经营任务常量 */
    public static final String TASK_TYPE_OPERATING = "OPERATING";
    public static final String SETTLE_STATUS_ACTIVE = "ACTIVE";
    public static final String SETTLE_STATUS_UNLOCKED = "UNLOCKED";
    public static final String EXTERNAL_SUPPORT_WARNING = "非本基地人员不计入本基地绩效与薪酬";
    public static final int DAILY_QTY_MAX = 1000000;
    public static final int TASK_STATUS_RUNNING = 1;
    public static final int TASK_STATUS_DONE = 2;
    public static final int TASK_STATUS_TERMINATED = 3;

    /** 项目侧 / 老任务协同权限点（自持词值，禁跨域引 project/base/settle 常量） */
    public static final String POINT_PROJECT_PARTY = "project.party";
    public static final String POINT_PROJECT_PRICE = "project.price";
    public static final String POINT_SETTLE_APPLY = "settle.apply";
    public static final String POINT_SETTLE_BIZ_APPROVE = "settle.bizApprove";
    public static final String POINT_LEGACY_TASK_MANAGE = "act:basetask.manage";
    public static final String POINT_LEGACY_TASK_MEMBER = "act:basetask.member";
    public static final String POINT_ATTENDANCE_SCHEDULE_EDIT = "attendance.schedule.edit";
    public static final String POINT_ATTENDANCE_ADJUST_EDIT = "attendance.adjust.edit";

    public static final String PARAM_BASE_ID = "baseId";
    public static final String PARAM_PROJECT_ID = "projectId";
    public static final String PARAM_PROJECT_CODE = "projectCode";
    public static final String PARAM_TASK_ID = "taskId";
    public static final String PARAM_YM = "ym";
    public static final String PARAM_STATUS = "status";
    public static final String PARAM_EMP_ID = "empId";
    public static final String PARAM_DATE = "date";
    public static final String PARAM_FROM = "fromDate";
    public static final String PARAM_TO = "toDate";
    public static final String PARAM_YEAR = "year";
    public static final String PARAM_MONTH = "month";
    public static final String PARAM_SETTLE_ID = "settleId";
    public static final String PARAM_TASK_IDS_CSV = "taskIdsCsv";

    /** 固定「基地支出申请表」审批类型码 (V469; 2000+ 预设型) */
    public static final int EXPENSE_APPROVAL_FORM_TYPE = 2140;
    /** 基地支出分类字典编码（与 sys_dict_type 同值，供审批 dictPick 控件绑定） */
    public static final String EXPENSE_CATEGORY_DICT_TYPE = "base_expense_category";
    /** 基地支出分类禁建名称（自营工资归基地薪酬域） */
    public static final String FORBIDDEN_CATEGORY_NAME = "自营工资";
    /** 基地支出单号前缀 */
    public static final String EXPENSE_CODE_PREFIX = "BEX";
    /** 支出单号随机字符表（去除易混位） */
    public static final String EXPENSE_CODE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    /** 基地支出操作留痕动作 */
    public static final String EXPENSE_ACTION_CREATE = "CREATE";
    public static final String EXPENSE_ACTION_UPDATE = "UPDATE";
    public static final String EXPENSE_ACTION_VOID = "VOID";
    public static final String EXPENSE_ACTION_APPROVE = "APPROVE";
    public static final String EXPENSE_ACTION_PAYMENT = "PAYMENT";
    public static final String EXPENSE_ACTION_STOP_FOLLOW = "STOP_FOLLOW";
    public static final String EXPENSE_ACTION_RESUME_FOLLOW = "RESUME_FOLLOW";

    /** 需付款基地支出付款进度状态词 */
    public static final String PAYMENT_STATUS_UNPAID = "待付款";
    public static final String PAYMENT_STATUS_UNDERPAID = "少付";
    public static final String PAYMENT_STATUS_OVERPAID = "多付";
    public static final String PAYMENT_STATUS_SETTLED = "已对平";

    /** 2140 基地支出申请表控件实例键（与 V469 模板定义一致） */
    public static final String CTRL_KEY_BASE = "base";
    public static final String CTRL_KEY_CATEGORY = "dictPick";
    public static final String CTRL_KEY_OCCURRED_ON = "date";
    public static final String CTRL_KEY_ATTRIBUTION_MONTH = "text";
    public static final String CTRL_KEY_REASON = "textarea";
    public static final String CTRL_KEY_PAYER_ENTITY = "text#2";
    public static final String CTRL_KEY_PAYEE_NAME = "text#3";
    public static final String CTRL_KEY_PAYEE_BANK = "text#4";
    public static final String CTRL_KEY_PAYEE_ACCOUNT = "text#5";
    public static final String CTRL_KEY_EXPECTED_PAY_DATE = "date#2";
    public static final String CTRL_SNAPSHOT_KEY_CTRLS = "ctrls";
    public static final String CTRL_SNAPSHOT_KEY_K = "k";
    public static final String CTRL_SNAPSHOT_KEY_V = "v";
    public static final String CTRL_ENTITY_ID = "id";
    public static final String CTRL_ENTITY_NAME = "name";
    public static final String FILE_ID = "id";
    public static final String FILE_NAME = "name";
    public static final String FILE_SIZE = "size";
    public static final String FILE_TYPE = "type";
    public static final String FILE_PATH = "path";

    public static final String PARAM_CATEGORY_ID = "categoryId";
    public static final String PARAM_APPROVAL_FORM_ID = "approvalFormId";
    public static final String PARAM_FORM_TYPE = "formType";
    public static final String PARAM_ID = "id";
    public static final String PARAM_EXPENSE_ID = "expenseId";
    public static final String PARAM_SERIAL_NO = "serialNo";

    /** 权限点 1: 基地经营查看与导出（不含逐人工资） */
    public static final String POINT_VIEW = "baseoperating.view";
    /** 权限点 2: 基地任务与内部结算维护 */
    public static final String POINT_TASK = "baseoperating.task";
    /** 权限点 3: 基地支出与经营微调维护 */
    public static final String POINT_EXPENSE = "baseoperating.expense";
    /** 权限点 4: 基地支出付款登记 */
    public static final String POINT_PAYMENT = "baseoperating.payment";
    /** 权限点 5: 基地薪酬核算 */
    public static final String POINT_PAYROLL = "baseoperating.payroll";
    /** 权限点 6: 基地薪酬发放确认 */
    public static final String POINT_PAYCONFIRM = "baseoperating.payconfirm";

    /** 全部 6 组基地经营功能权限（基地切换器等公共读入口持任一点即可访问） */
    public static final String[] ALL_OPERATING_POINTS = {
        POINT_VIEW, POINT_TASK, POINT_EXPENSE, POINT_PAYMENT, POINT_PAYROLL, POINT_PAYCONFIRM
    };
    /** 基地考勤查看与导出所需任一功能点（查看或薪酬核算） */
    public static final String[] ATT_VIEW_POINTS = {POINT_VIEW, POINT_PAYROLL};

    /** 账号数据域配置点（复用于总部兼管基地范围配置，与 SysadminConstants.USER_DATA_SCOPE_POINT 同词） */
    public static final String POINT_SYSADMIN_DATASCOPE = "sysadmin.datascope";

    /** 管理员与供应商角色编码（与 PermissionConstants/SysadminConstants 同值自持，禁跨域引 system） */
    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_SUPPLIER = "supplier";
    /** 供应商账号类型码 */
    public static final int USER_TYPE_SUPPLIER = 1;

    /** 基地访问范围模式: DEFAULT=默认仅所属基地 / SPECIFIED=指定基地 / ALL=全部启用基地 */
    public static final String SCOPE_DEFAULT = "DEFAULT";
    public static final String SCOPE_SPECIFIED = "SPECIFIED";
    public static final String SCOPE_ALL = "ALL";
    /** 解析态专用: 管理员全基地 / 无访问范围 */
    public static final String SCOPE_ADMIN = "ADMIN";
    public static final String SCOPE_NONE = "NONE";

    public static final Set<String> LEGAL_SCOPE_MODES = Set.of(SCOPE_DEFAULT, SCOPE_SPECIFIED, SCOPE_ALL);

    /** 员工在职状态值域（1 试用 / 2 正式 / 3 待离职） */
    public static final int EMPLOYEE_ON_DUTY_MIN = 1;
    public static final int EMPLOYEE_ON_DUTY_MAX = 3;

    public static final String PARAM_USER_ID = "userId";

    private BaseOperatingConstants() {
    }
}
