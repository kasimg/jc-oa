package com.jc.oa.common.web;

/**
 * 框架层错误码 — 与 openspec/specs/_errors.md 同步登记 (p0-bootstrap)。
 * 业务模块错误码 (SYS-xxxx / STL-xxxx ...) 各模块独立枚举, 禁在此堆放。
 */
public enum CommonErrorCode implements ErrorCode {

    /** COMMON-0001 参数校验失败 */
    VALIDATION_FAILED("COMMON-0001", "参数校验失败"),

    /** COMMON-0002 资源不存在 / 路由不存在 */
    NOT_FOUND("COMMON-0002", "资源不存在"),

    /** COMMON-0003 请求方法不支持 (HTTP 405; 方法错配不再借用 NOT_FOUND 码) */
    METHOD_NOT_ALLOWED("COMMON-0003", "请求方法不支持"),

    /** AUTH-401 未登录 / 会话失效 (P1 scaffold-auth-login 接线) */
    UNAUTHORIZED("AUTH-401", "未登录或会话已失效"),

    /** AUTH-403 无权限 (P1 scaffold-rbac 接线) */
    FORBIDDEN("AUTH-403", "无权访问"),

    /** COMMON-0004 发号域不认识 (common.code 通用发号; 各域自版发号器各自新码) */
    CODE_DOMAIN_BAD("COMMON-0004", "未知发号域: {}"),

    /** SYS-500 未捕获系统异常 */
    SYSTEM_ERROR("SYS-500", "系统异常, 请稍后重试");

    private final String code;
    private final String message;

    CommonErrorCode(String code, String message) {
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
