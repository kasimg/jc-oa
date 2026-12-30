package com.jc.oa.baseoperating;

import com.jc.oa.common.web.ErrorCode;

/**
 * 基地经营域错误码（BASEOP-1001~1007）。
 */
public enum BaseOperatingErrorCode implements ErrorCode {

    /** BASEOP-1001 当前账号无权访问目标基地 */
    NO_BASE_ACCESS("BASEOP-1001", "当前账号无权访问该基地数据"),

    /** BASEOP-1002 目标基地不存在或未启用基地经营核算 */
    BASE_NOT_ENABLED("BASEOP-1002", "基地不存在或未启用基地经营核算"),

    /** BASEOP-1003 缺少基地选择（空条件绝不放宽为全部基地） */
    BASE_ID_REQUIRED("BASEOP-1003", "请先选择基地"),

    /** BASEOP-1004 基地访问范围模式非法 */
    SCOPE_MODE_INVALID("BASEOP-1004", "基地访问范围模式不合法"),

    /** BASEOP-1005 指定基地模式下未选择基地 */
    SCOPE_BASES_REQUIRED("BASEOP-1005", "指定基地模式下请至少选择一个已启用基地"),

    /** BASEOP-1006 账号不存在或已删除 */
    USER_NOT_FOUND("BASEOP-1006", "账号不存在或已删除"),

    /** BASEOP-1007 缺少对应的基地经营功能权限 */
    POINT_REQUIRED("BASEOP-1007", "缺少对应的基地经营功能权限"),

    /** BASEOP-1010 支出分类不存在或已删除 */
    EXPENSE_CATEGORY_NOT_FOUND("BASEOP-1010", "支出分类不存在或已删除"),

    /** BASEOP-1011 支出分类名称已存在 */
    EXPENSE_CATEGORY_DUPLICATE("BASEOP-1011", "支出分类名称「{}」已存在"),

    /** BASEOP-1012 自营工资禁止作为基地支出分类 */
    EXPENSE_CATEGORY_FORBIDDEN("BASEOP-1012", "「自营工资」属于基地薪酬，不能作为基地支出分类"),

    /** BASEOP-1013 已引用分类仅可停用不可物理删除 */
    EXPENSE_CATEGORY_REFERENCED("BASEOP-1013", "该支出分类已被历史单据或记录引用，不能删除，仅可停用"),

    /** BASEOP-1014 支出分类已停用 */
    EXPENSE_CATEGORY_DISABLED("BASEOP-1014", "所选支出分类已停用，请选择有效分类"),

    /** BASEOP-1015 基地支出记录不存在 */
    EXPENSE_NOT_FOUND("BASEOP-1015", "基地支出记录不存在"),

    /** BASEOP-1016 支出金额须大于 0 */
    EXPENSE_AMOUNT_INVALID("BASEOP-1016", "支出金额须大于 0"),

    /** BASEOP-1017 费用归属月格式不合法 */
    EXPENSE_MONTH_INVALID("BASEOP-1017", "费用归属月格式须为 yyyy-MM"),

    /** BASEOP-1018 终审通过需付款单审批字段严格冻结 */
    EXPENSE_APPROVAL_FROZEN("BASEOP-1018", "终审通过的需付款基地支出审批字段已冻结，不可修改；如需更正请作废后复制原单重提"),

    /** BASEOP-1019 已作废支出不可重复操作 */
    EXPENSE_ALREADY_VOIDED("BASEOP-1019", "该基地支出已作废，不可修改或重复作废"),

    /** BASEOP-1020 作废原因必填 */
    EXPENSE_VOID_REASON_REQUIRED("BASEOP-1020", "请填写作废原因"),

    /** BASEOP-1021 仅备案作废入口拦截需付款单 */
    EXPENSE_FILING_VOID_ONLY("BASEOP-1021", "仅「仅备案」记录可在此作废；需付款支出作废请由财务在付款管理处理"),

    /** BASEOP-1022 基地支出申请表字段校验失败 */
    EXPENSE_APPROVAL_FIELD_INVALID("BASEOP-1022", "{}"),

    /** BASEOP-1023 仅有效需付款支出可登记收付流水 */
    EXPENSE_PAYMENT_NOT_PAYABLE("BASEOP-1023", "仅有效的需付款基地支出可登记收付流水"),

    /** BASEOP-1024 收付流水金额不能为 0 */
    EXPENSE_PAYMENT_AMOUNT_ZERO("BASEOP-1024", "收付流水金额不能为 0"),

    /** BASEOP-1025 流水号必填 */
    EXPENSE_PAYMENT_SERIAL_REQUIRED("BASEOP-1025", "请填写银行或资金流水号"),

    /** BASEOP-1026 流水号防重 */
    EXPENSE_PAYMENT_SERIAL_DUPLICATE("BASEOP-1026", "流水号「{}」已登记，请勿重复提交"),

    /** BASEOP-1027 付款账户必填 */
    EXPENSE_PAYMENT_ACCOUNT_REQUIRED("BASEOP-1027", "请填写付款账户"),

    /** BASEOP-1028 已登记收付流水的支出单禁止作废（即使累计净实付已归零） */
    EXPENSE_VOID_HAS_PAYMENTS("BASEOP-1028", "该支出单已登记收付流水，禁止作废"),

    /** BASEOP-1029 财务软作废入口仅限需付款支出 */
    EXPENSE_VOID_PAYABLE_ONLY("BASEOP-1029", "仅需付款基地支出可在此由财务软作废"),

    /** BASEOP-1030 仅有效需付款支出可操作跟进状态 */
    EXPENSE_FOLLOW_UP_NOT_PAYABLE("BASEOP-1030", "仅有效需付款基地支出可操作跟进状态"),

    /** BASEOP-1031 任务已结束，不能再操作 */
    TASK_NOT_RUNNING("BASEOP-1031", "任务已结束，不能再操作"),

    /** BASEOP-1032 请选择项目执行计价明细 */
    TASK_PRICING_DETAIL_REQUIRED("BASEOP-1032", "请选择项目执行计价明细"),

    /** BASEOP-1033 所选执行计价明细不存在或不属于该项目 */
    TASK_PRICING_DETAIL_NOT_FOUND("BASEOP-1033", "所选执行计价明细不存在或不属于该项目"),

    /** BASEOP-1034 组长只能选择已挂载本基地的项目执行计价明细 */
    TASK_PRICING_DETAIL_NOT_MOUNTED("BASEOP-1034", "组长只能选择已挂载本基地的项目执行计价明细"),

    /** BASEOP-1035 该任务当月已量结，请先解锁后再重结 */
    TASK_MONTH_ALREADY_SETTLED("BASEOP-1035", "该任务当月已量结，请先解锁后再重结"),

    /** BASEOP-1036 该任务当月尚未量结或已解锁 */
    TASK_SETTLE_NOT_ACTIVE("BASEOP-1036", "该任务当月尚未量结或已解锁"),

    /** BASEOP-1037 月份格式须为 yyyy-MM */
    TASK_YM_INVALID("BASEOP-1037", "月份格式须为 yyyy-MM"),

    /** BASEOP-1038 不能量结未来月份 */
    TASK_YM_FUTURE("BASEOP-1038", "不能量结未来月份"),

    /** BASEOP-1039 该月没有在册成员或日报记录，无法量结 */
    TASK_SETTLE_EMPTY("BASEOP-1039", "该月没有在册成员或日报记录，无法量结"),

    /** BASEOP-1040 仅项目负责人或本基地任务维护人员可执行此操作 */
    TASK_PROJECT_ACCESS_DENIED("BASEOP-1040", "仅项目负责人或本基地任务维护人员可执行此操作"),

    /** BASEOP-1041 任务负责人必须是可用的在职员工 */
    TASK_LEADER_UNAVAILABLE("BASEOP-1041", "任务负责人必须是可用的在职员工"),

    /** BASEOP-1042 所选员工不存在或已不可用 */
    TASK_EMP_UNAVAILABLE("BASEOP-1042", "所选员工不存在或已不可用"),

    /** BASEOP-1043 结束状态仅支持已完成(2)或已终止(3) */
    TASK_CLOSE_STATUS_INVALID("BASEOP-1043", "结束状态仅支持已完成(2)或已终止(3)"),

    /** BASEOP-1044 工作量须在 0 至上限之间 */
    TASK_DAILY_QTY_INVALID("BASEOP-1044", "工作量须在 0 至 {} 之间"),

    /** BASEOP-1045 日报日期格式须为 yyyy-MM-dd 且不能晚于今天 */
    TASK_DAILY_DATE_INVALID("BASEOP-1045", "日报日期须为有效日期且不能晚于今天"),

    /** BASEOP-1046 项目不存在或已删除 */
    TASK_PROJECT_NOT_FOUND("BASEOP-1046", "项目不存在或已删除"),

    /** BASEOP-1047 成员操作类型仅支持 1加入 / 2退出 */
    TASK_MEMBER_ACTION_INVALID("BASEOP-1047", "成员操作类型仅支持 1加入 / 2退出"),

    /** BASEOP-1048 基地经营任务不存在或已删除 */
    TASK_NOT_FOUND("BASEOP-1048", "基地经营任务不存在或已删除"),

    /** BASEOP-1050 基地内部结算月单不存在 */
    INTERNAL_SETTLE_NOT_FOUND("BASEOP-1050", "内部结算月单不存在"),

    /** BASEOP-1051 基地内部结算明细不存在或已删除 */
    INTERNAL_SETTLE_LINE_NOT_FOUND("BASEOP-1051", "内部结算明细不存在或已删除"),

    /** BASEOP-1052 执行计价明细尚未挂载到目标基地 */
    INTERNAL_SETTLE_DETAIL_NOT_MOUNTED("BASEOP-1052", "该执行计价明细尚未挂载到目标基地"),

    /** BASEOP-1053 归属月格式不合法 */
    INTERNAL_SETTLE_MONTH_INVALID("BASEOP-1053", "归属月格式须为 yyyy-MM"),

    /** BASEOP-1054 不能录入未来月份的内部结算 */
    INTERNAL_SETTLE_MONTH_FUTURE("BASEOP-1054", "不能录入未来月份的内部结算"),

    /** BASEOP-1055 核准完成量须大于等于 0 */
    INTERNAL_SETTLE_QTY_INVALID("BASEOP-1055", "核准完成量须大于等于 0"),

    /** BASEOP-1056 执行结算单价须大于等于 0 */
    INTERNAL_SETTLE_PRICE_INVALID("BASEOP-1056", "执行结算单价须大于等于 0"),

    /** BASEOP-1057 系数须为 0 至 100 的整数 */
    INTERNAL_SETTLE_COEF_INVALID("BASEOP-1057", "系数须为 0 至 100 的整数"),

    /** BASEOP-1058 编辑或删除内部结算明细须填写原因 */
    INTERNAL_SETTLE_REASON_REQUIRED("BASEOP-1058", "编辑或删除内部结算明细须填写原因"),

    /** BASEOP-1059 仅项目负责人/商务或本基地任务维护人员可执行此操作 */
    INTERNAL_SETTLE_ACCESS_DENIED("BASEOP-1059", "仅项目负责人/商务或本基地任务维护人员可执行此操作"),

    /** BASEOP-1060 奖惩金额超出允许范围 */
    INTERNAL_SETTLE_BONUS_INVALID("BASEOP-1060", "奖惩金额超出允许范围"),

    /** BASEOP-1061 经营微调金额不能为 0 */
    ADJUSTMENT_AMOUNT_ZERO("BASEOP-1061", "经营微调金额不能为 0"),

    /** BASEOP-1062 请填写经营微调原因 */
    ADJUSTMENT_REASON_REQUIRED("BASEOP-1062", "请填写经营微调原因");

    private final String code;
    private final String message;

    BaseOperatingErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
