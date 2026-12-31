package com.jc.oa.common.security;

/**
 * 安全域共享常量 (permit 名单 / 首登改密), 收编自散落字面量。
 * permit 名单 S2 定稿即冻结 (backend-plan 互不干扰规则 1/2): 内容禁改, 收编只挪位置。
 */
public final class SecurityConstants {

    /** 存活探针 (MustChangePasswordFilter 放行判据与 permit 名单同键) */
    public static final String PING_PATH = "/api/ping";

    /** 主站登录前缀 (首登改密期唯一放行族) */
    public static final String AUTH_PREFIX = "/api/auth/";

    /**
     * 门户认证前置端点 (匿名可达, PERMIT_PATHS 内同名字面): 不挂改密闸 —— 带 mustChange
     * 旧会话重登/激活不该被拦, 否则登录接口自身 403 死锁 (kasim 2026-10-18 实测)。
     */
    public static final String[] PORTAL_ANON_PATHS = {
            "/api/portal/login",
            "/api/portal/invite-info",
            "/api/portal/activate"};

    /** dev 环境专用文档放行路径 (staging/prod 关闭且不匿名放行) */
    public static final String[] DEV_DOC_PATHS = {
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html"};

    /** permit 名单 (SecurityConfig.requestMatchers 整组引用) */
    public static final String[] PERMIT_PATHS = {
            PING_PATH,
            "/api/auth/login",
            "/api/portal/login",
            "/api/portal/invite-info",
            "/api/portal/activate",
            // D-sup 先例: 入职登记表候选人自助填报, 一次性 token 即凭证 (匿名打开链接无会话)
            "/api/portal/entry/**",
            "/error",
            "/favicon.ico"};

    /** 首登强制改密期的 403 文案 */
    public static final String MUST_CHANGE_PASSWORD_TEXT = "请先修改初始密码";

    /** 会话主体默认授权 (ROLE_ 前缀 Spring 约定) */
    public static final String ROLE_USER = "ROLE_USER";

    private SecurityConstants() {
    }
}
