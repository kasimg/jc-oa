package com.jc.oa.common.audit;

import java.util.Set;

/**
 * 审计域共享常量 (轮6 ② sys_op_log): 掩码键/截断上限/占位键/认证面豁免/日志文案。
 */
public final class AuditConstants {

    /** 敏感键片段 (键名小写含之即掩码, 覆盖凭据族与 password/passwd/pwd) */
    public static final String MASK_KEY_PASSWORD = "password";
    public static final String MASK_KEY_PWD = "pwd";
    public static final Set<String> MASK_QUERY_SUBSTRINGS = Set.of(
            "password", "pwd", "token", "secret", "apikey", "api_key",
            "accesskey", "access_key", "authorization");
    public static final Set<String> MASK_BODY_SUBSTRINGS = Set.of(
            "password", "pwd", "token", "secret", "apikey", "api_key",
            "accesskey", "access_key", "authorization",
            "idcard", "id_card", "identityno",
            "bankaccount", "bank_account", "bankcard", "bank_card");
    public static final Set<String> MASK_BODY_EXACT_KEYS = Set.of(
            "idno", "id_no", "cardno", "card_no", "accountno", "account_no");

    /** 掩码占位 */
    public static final String MASK_MARKER = "***";

    /** params 序列化字符上限 (超出换 truncated 占位, 保 JSONB 列恒合法) */
    public static final int PARAMS_MAX_CHARS = 32768;

    /** 超限占位键 */
    public static final String KEY_TRUNCATED = "truncated";
    public static final String KEY_PREVIEW = "preview";

    /** 多参时的参数键模板 (arg0/arg1…) */
    public static final String FMT_ARG_KEY = "arg%d";

    /** URI 与 query 串连接符 */
    public static final String URI_QUERY_SEP = "?";

    /**
     * 审计豁免 = 纯认证面三端点 (登录/门户登录/门户激活, 各有 sys_login_log 或激活链留痕)。
     * 审计覆盖刀 (2026-10-31) 前豁免整张 SecurityConstants.PERMIT_PATHS, 把匿名入职登记表
     * 提交 /api/portal/entry/{token} 这条真业务写也放掉了; 现收窄为仅认证动作, 该端点改入账
     * (userId 空, URI 落模板键, token 不落库)。
     */
    public static final Set<String> AUTH_EXEMPT_PATHS = Set.of(
            "/api/auth/login", "/api/portal/login", "/api/portal/activate");

    /** 落库失败日志文案 (审计不反噬业务, 仅 warn) */
    public static final String LOG_INSERT_FAIL = "sys_op_log 落库失败, 已忽略";

    /** 分页参数默认值字符串 (@RequestParam defaultValue 用; 轮6 ③) */
    public static final String PAGE_DEFAULT = "1";
    public static final String SIZE_DEFAULT = "20";

    private AuditConstants() {
    }
}
