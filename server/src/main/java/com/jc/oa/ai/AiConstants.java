package com.jc.oa.ai;

import java.util.List;

/**
 * AI 接入域共享常量 (刀1 地基): 版本前缀 / 密钥形状 / 有效期档位 / 认人口径。
 */
public final class AiConstants {

    /** AI 版本化接口前缀 */
    public static final String API_PREFIX = "/api/ai/v1";
    /** 密钥明文前缀 */
    public static final String RAW_KEY_PREFIX = "oak_";
    /** 密钥明文形状: oak_ + Base64Url 无填充 32 字节 (43 字符) */
    public static final String RAW_KEY_SHAPE = "^oak_[A-Za-z0-9_-]{43}$";
    /** 密钥名称最大长度 */
    public static final int NAME_MAX = 50;
    /** 有效期可选天数 */
    public static final List<Integer> TTL_DAYS = List.of(30, 90, 180, 365);
    /** 授权请求头名 */
    public static final String HEADER_AUTHORIZATION = "Authorization";
    /** Bearer 方案前缀 */
    public static final String BEARER_PREFIX = "Bearer ";
    /** 请求属性: 认人结果 */
    public static final String ATTR_KEY_PRINCIPAL = "ai.keyPrincipal";
    /** sys_user.status 启用值 */
    public static final int USER_STATUS_ENABLED = 0;
    /** sys_user.user_type 内部员工值 */
    public static final int USER_TYPE_INTERNAL = 0;
    /** AI 信封成功码 */
    public static final String OK_CODE = "OK";
    /** AI 信封成功文案 */
    public static final String OK_TEXT = "成功";
    /** 校验文案: 请求体 JSON 不可读兜底 */
    public static final String TEXT_BAD_JSON = "请求体不是合法 JSON";
    /** 校验文案: 其余框架参数类异常兜底 */
    public static final String TEXT_BAD_PARAM = "请求参数不合法";
    /** 校验文案: 无字段级细节时的总兜底 */
    public static final String TEXT_VALIDATION_FAILED = "参数校验失败";
    /** 解析批量条目上限 */
    public static final int RESOLVE_BATCH_MAX = 500;
    /** 解析条目 sourceRef 最大长度 */
    public static final int SOURCE_REF_MAX = 100;
    /** 解析条目待匹配名称最大长度 */
    public static final int RESOLVE_NAME_MAX = 200;
    /** 解析条目消歧账号名最大长度 */
    public static final int RESOLVE_USERNAME_MAX = 64;
    /** 解析逐项文案: 未找到匹配项 */
    public static final String TEXT_NOT_FOUND = "未找到匹配项";
    /** 解析逐项文案: 多个候选 */
    public static final String TEXT_AMBIGUOUS = "匹配到多个候选, 请补充区分信息";
    /** 解析逐项码: 客户未找到 */
    public static final String CODE_CUSTOMER_NOT_FOUND = "CUSTOMER_NOT_FOUND";
    /** 解析逐项码: 客户多个候选 */
    public static final String CODE_CUSTOMER_AMBIGUOUS = "CUSTOMER_AMBIGUOUS";
    /** 解析逐项码: 员工未找到 */
    public static final String CODE_EMPLOYEE_NOT_FOUND = "EMPLOYEE_NOT_FOUND";
    /** 解析逐项码: 员工多个候选 */
    public static final String CODE_EMPLOYEE_AMBIGUOUS = "EMPLOYEE_AMBIGUOUS";
    /** 批量项目条目上限 */
    public static final int PROJECT_BATCH_MAX = 500;
    /** 幂等键请求头 */
    public static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    /** 幂等键最大长度 */
    public static final int IDEMPOTENCY_KEY_MAX = 100;
    /** 项目名称最大长度 */
    public static final int PROJECT_NAME_MAX = 200;
    /** 队列最大长度 */
    public static final int QUEUE_MAX = 100;
    /** 备注最大长度 */
    public static final int REMARK_MAX = 500;
    /** 审计 error_reason 最大长度 */
    public static final int ERROR_REASON_MAX = 500;
    /** 审计来源 */
    public static final String AUDIT_SOURCE = "AI_HTTP_V1";
    /** 审计操作: 项目预检 */
    public static final String OP_PROJECT_PREVIEW = "projects.preview";
    /** 审计操作: 批量创建 */
    public static final String OP_PROJECT_BATCH_CREATE = "projects.batch-create";
    /** 审计操作: 项目核验 */
    public static final String OP_PROJECT_GET = "projects.get";
    /** 审计操作: 需求预检 */
    public static final String OP_DEMAND_PREVIEW = "demands.preview";
    /** 审计操作: 需求正式提交 */
    public static final String OP_DEMAND_SUBMIT = "demands.submit";
    /** 审计操作: 需求提交幂等重放 */
    public static final String OP_DEMAND_SUBMIT_REPLAY = "demands.submit.replay";
    /** 审计操作: 需求进度跟踪 */
    public static final String OP_DEMAND_GET = "demands.get";
    /** 审计操作: 经营总览查询 */
    public static final String OP_OPERATING_OVERVIEW = "operating.overview";
    /** 审计操作: 经营总览汇总查询 */
    public static final String OP_OPERATING_SUMMARY = "operating.summary";
    /** 审计操作: 多维经营分析查询 */
    public static final String OP_OPERATING_ANALYSIS = "operating.analysis";
    /** 审计操作: 项目全期预估与经营核算状态查询 */
    public static final String OP_OPERATING_FORECAST = "operating.forecast";
    /** 审计操作: 经营来源单据下钻 */
    public static final String OP_OPERATING_DETAIL = "operating.detail";
    /** 审计操作: 密钥失效/撤销拦截 */
    public static final String OP_KEY_BLOCKED = "auth.key-blocked";
    /** 审计操作: 外部 Agent 敏感金额确认拦截 */
    public static final String OP_OPERATING_CONFIRM = "operating.confirm";
    /** 审计操作: 项目检索 */
    public static final String OP_PROJECT_RESOLVE = "projects.resolve";
    /** 审计操作: 结算申请筛选查询 */
    public static final String OP_SETTLE_APPLIES = "settle.applies";
    /** 审计操作: 商务退回预检 */
    public static final String OP_SETTLE_RETURN_PREVIEW = "settle.applies.return-preview";
    /** 审计操作: 商务退回批量执行 */
    public static final String OP_SETTLE_RETURN_BATCH = "settle.applies.return-batch";
    /** 审计操作: 商务退回批量执行幂等重放 */
    public static final String OP_SETTLE_RETURN_BATCH_REPLAY = "settle.applies.return-batch.replay";
    /** 审计操作: 排班 Excel 导入预检 */
    public static final String OP_ATTENDANCE_SCHEDULE_PREVIEW = "attendance.schedule.preview";
    /** 审计操作: 排班 Excel 对外导入 */
    public static final String OP_ATTENDANCE_SCHEDULE_IMPORT = "attendance.schedule.import";
    /** 逐项码: 入参不合法 */
    public static final String CODE_INVALID_INPUT = "INVALID_INPUT";
    /** 商务退回逐项码: 快照不匹配 */
    public static final String CODE_SNAPSHOT_MISMATCH = "SNAPSHOT_MISMATCH";
    /** 逐项码: 项目负责人不在候选池 */
    public static final String CODE_PERSONNEL_NOT_IN_POOL = "PERSONNEL_NOT_IN_POOL";
    /** 逐项码: 商务负责人不在客户名单 */
    public static final String CODE_BIZ_OWNER_NOT_IN_POOL = "BIZ_OWNER_NOT_IN_POOL";
    /** 逐项码: 项目助理不在候选池 */
    public static final String CODE_ASSISTANT_NOT_IN_POOL = "ASSISTANT_NOT_IN_POOL";
    /** 逐项码: 客户环节无效 */
    public static final String CODE_CUSTOMER_STAGE_INVALID = "CUSTOMER_STAGE_INVALID";
    /** 逐项码: 计价行无效 */
    public static final String CODE_PRICING_ROW_INVALID = "PRICING_ROW_INVALID";
    /** 逐项码: 客户环节缺计价行 */
    public static final String CODE_PRICING_STAGE_ROW_MISSING = "PRICING_STAGE_ROW_MISSING";
    /** 逐项码: 对接人不属于该客户 */
    public static final String CODE_CONTACT_NOT_IN_CUSTOMER = "CONTACT_NOT_IN_CUSTOMER";
    /** 逐项码: 项目名含客户信息 */
    public static final String CODE_PROJECT_NAME_CONTAINS_CUSTOMER = "PROJECT_NAME_CONTAINS_CUSTOMER";
    /** 逐项码: 同客户同名项目 */
    public static final String CODE_PROJECT_NAME_DUP = "PROJECT_NAME_DUP";
    /** 逐项码: 项目数据不合法 */
    public static final String CODE_PROJECT_INVALID = "PROJECT_INVALID";
    /** 逐项码: 系统错误 (同 AiErrorCode.SYSTEM_ERROR 值) */
    public static final String CODE_SYSTEM_ERROR = "AI-0004";
    /** 固定文案: 同名跳过 */
    public static final String TEXT_NAME_DUP = "同客户下已存在同名项目，已跳过";
    /** 固定文案: 项目名泄露客户信息 */
    public static final String TEXT_NAME_LEAK = "项目名称包含客户信息，请改名";
    /** 固定文案: 项目不存在或不可见 */
    public static final String TEXT_PROJECT_NOT_FOUND = "项目不存在或不可见";
    /** 固定文案: 项目数据不合法 */
    public static final String TEXT_PROJECT_INVALID = "项目数据不合法，请核对后重试";
    /** 固定文案: 客户环节缺计价行 */
    public static final String TEXT_PRICING_STAGE_ROW_MISSING = "每个客户环节至少需要一条计价行";
    /** 固定文案: 客户不存在或不可见 */
    public static final String TEXT_CUSTOMER_NOT_FOUND = "客户不存在或不可见";
    /** 固定文案: 部分成功 */
    public static final String TEXT_PARTIAL = "部分成功";
    /** 固定文案: 商务负责人不在客户名单 */
    public static final String TEXT_BIZ_OWNER_NOT_IN_POOL = "商务负责人不在该客户名单内";
    /** 固定文案: 项目助理不在候选名单 */
    public static final String TEXT_ASSISTANT_NOT_IN_POOL = "项目助理不在候选名单内";
    /** 固定文案: 对接人不属于客户 */
    public static final String TEXT_CONTACT_NOT_IN_CUSTOMER = "客户对接人不属于该客户";
    /** 固定文案: 客户环节无效 */
    public static final String TEXT_CUSTOMER_STAGE_INVALID = "客户环节无效或与所选环节冲突";
    /** 固定文案: 计价行无效 */
    public static final String TEXT_PRICING_ROW_INVALID = "计价行不完整、值不在可选范围或重复";
    /** 固定文案: 开始时间格式错 */
    public static final String TEXT_START_DATE_FMT = "开始时间格式应为 yyyy-MM-dd";
    /** 固定文案: 结束时间格式错 */
    public static final String TEXT_DEADLINE_DATE_FMT = "结束时间格式应为 yyyy-MM-dd";
    /** 固定文案: 开始日期不能晚于截止日期 */
    public static final String TEXT_PERIOD_BAD = "开始日期不能晚于截止日期";
    /** 固定文案: 条目不能为空 (items 元素为 null) */
    public static final String TEXT_ITEM_REQUIRED = "条目不能为空";
    /** 固定文案: 项目负责人必填 */
    public static final String TEXT_PM_REQUIRED = "项目负责人必填，至少选一位";
    /** 固定文案: 商务负责人必填 */
    public static final String TEXT_BIZ_OWNER_REQUIRED = "商务负责人必填，至少选一位";
    /** 固定文案: 来源标识过长 */
    public static final String TEXT_SOURCE_REF_TOO_LONG = "sourceRef 不能超过 100 字";
    /** 固定文案: 项目名称必填 */
    public static final String TEXT_NAME_REQUIRED = "项目名称为必填";
    /** 固定文案: 项目名称过长 */
    public static final String TEXT_NAME_TOO_LONG = "项目名称不能超过 200 字";
    /** 固定文案: 客户必填 */
    public static final String TEXT_CUSTOMER_REQUIRED = "客户为必填";
    /** 固定文案: 项目负责人必填 */
    public static final String TEXT_PMS_REQUIRED = "项目负责人为必填";
    /** 固定文案: 商务负责人必填 */
    public static final String TEXT_BIZ_OWNERS_REQUIRED = "商务负责人为必填";
    /** 固定文案: 开始时间必填 */
    public static final String TEXT_STARTED_REQUIRED = "开始时间为必填";
    /** 固定文案: 客户环节必填 */
    public static final String TEXT_CUSTOMER_STAGE_REQUIRED = "客户环节为必填";
    /** 固定文案: 计价行必填 */
    public static final String TEXT_PRICING_ROWS_REQUIRED = "计价行为必填";
    /** 固定文案: 项目负责人不在候选名单 */
    public static final String TEXT_PERSONNEL_NOT_IN_POOL = "项目负责人不在候选名单内";
    /** 固定文案: 队列过长 */
    public static final String TEXT_QUEUE_TOO_LONG = "队列过长";
    /** 固定文案: 备注过长 */
    public static final String TEXT_REMARK_TOO_LONG = "备注过长";

    private AiConstants() {
    }
}
