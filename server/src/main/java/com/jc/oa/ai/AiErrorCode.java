package com.jc.oa.ai;

import com.jc.oa.common.web.ErrorCode;
import java.util.Map;

/**
 * AI 接入域错误码 (AI-0001~0018); 请求级拒绝走 HTTP 401/403, 其余 AI 口业务失败 HTTP 200 + NEEDS_INPUT。
 */
public enum AiErrorCode implements ErrorCode {

    /** AI-0001 密钥缺失/无效/过期/撤销/账号不可用 */
    UNAUTHORIZED("AI-0001", "密钥缺失、无效、已过期、已撤销或账号不可用"),

    /** AI-0002 账号须先改初始密码 */
    MUST_CHANGE_PASSWORD("AI-0002", "账号须先修改初始密码后才能使用 AI 接入"),

    /** AI-0003 AI 口入参校验失败 ({} = 首条字段原因) */
    VALIDATION_FAILED("AI-0003", "参数校验失败: {}"),

    /** AI-0004 未预期系统异常 (retryable=true) */
    SYSTEM_ERROR("AI-0004", "系统异常, 请稍后重试"),

    /** AI-0005 有效期不在档位 */
    TTL_INVALID("AI-0005", "有效期只能是 30、90、180、365 天"),

    /** AI-0006 密钥记录不存在或非本人 */
    KEY_NOT_FOUND("AI-0006", "密钥记录不存在"),

    /** AI-0007 仅内部员工账号可创建接入密钥 */
    INTERNAL_ONLY("AI-0007", "仅员工账号可创建接入密钥"),

    /** AI-0008 请求级拒绝 */
    FORBIDDEN("AI-0008", "无权执行该操作"),

    /** AI-0009 解析有未唯一匹配项 (data 保留逐项结果) */
    RESOLVE_NEEDS_INPUT("AI-0009", "输入未唯一匹配, 请查看 items 补充或修正"),

    /** AI-0010 项目预检/批量存在待处理条目 (data 保留逐项结果) */
    PROJECT_ITEMS_NEED_INPUT("AI-0010", "请求存在待处理条目, 请查看 items 逐项结果"),

    /** AI-0011 项目不存在或不可见 */
    PROJECT_NOT_FOUND("AI-0011", "项目不存在或不可见"),

    /** AI-0012 幂等键已用于不同的请求内容 */
    IDEMPOTENCY_CONFLICT("AI-0012", "Idempotency-Key 已用于不同的请求内容"),

    /** AI-0013 同一幂等键正在处理中 */
    IDEMPOTENCY_IN_PROGRESS("AI-0013", "同一请求正在处理中, 请稍后重试"),

    /** AI-0014 接口不存在 (HTTP 404) */
    API_NOT_FOUND("AI-0014", "接口不存在"),

    /** AI-0015 请求方法不支持 (HTTP 405) */
    METHOD_NOT_ALLOWED("AI-0015", "请求方法不支持"),

    /** AI-0016 需求预检或提交存在待补充项 (data 保留 issues 逐项结果) */
    DEMAND_NEEDS_INPUT("AI-0016", "需求预检或提交存在待补充项，请查看 issues"),

    /** AI-0017 需求不存在或不可见 */
    DEMAND_NOT_FOUND("AI-0017", "需求不存在或不可见"),

    /** AI-0018 敏感金额须由有权人员在 OA 正式确认, 外部 Agent 不能代办 */
    SENSITIVE_CONFIRM_REQUIRED("AI-0018", "敏感金额须由有权人员在 OA 正式确认，外部 Agent 不能代办"),

    /** AI-0019 商务退回预检存在需确认、快照漂移或不可退项 (data 保留完整逐项结果) */
    SETTLE_RETURN_NEEDS_INPUT("AI-0019", "商务退回存在需确认、快照漂移或不可退项，请查看 units 明细"),

    /** AI-0020 排班 Excel 导入校验未通过 (data 保留 preview/import 视图与 errors 明细) */
    SCHEDULE_IMPORT_NEEDS_INPUT("AI-0020", "排班导入校验未通过，请查看 errors 明细");

    /** 唯一约束名 → 业务码 (DupKeyGuard 撞号翻译) */
    public static final Map<String, ErrorCode> DUP_UKS = Map.of(
            "uk_ai_api_key_digest", SYSTEM_ERROR);

    private final String code;
    private final String message;

    AiErrorCode(String code, String message) {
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
