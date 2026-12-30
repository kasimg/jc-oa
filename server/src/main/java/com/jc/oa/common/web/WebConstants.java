package com.jc.oa.common.web;

/**
 * web 框架层共享常量 (traceId 协议 / envelope 文案 / 探针状态), 收编自散落字面量。
 */
public final class WebConstants {

    /** 上游传入 / 响应写回的 traceId 请求头 (TraceIdFilter.HEADER 单源) */
    public static final String TRACE_HEADER = "X-Trace-Id";

    /** MDC 里 traceId 的键 (TraceIdFilter 写 / ApiResult envelope 读) */
    public static final String MDC_KEY = "traceId";

    /** envelope 成功文案 (ApiResult.ok 单源) */
    public static final String OK_TEXT = "成功";

    /** envelope 成功码 (ApiResult.OK 单源; 前端按 code==="OK" 判) */
    public static final String OK_CODE = "OK";

    /** 存活探针状态串 (compose healthcheck / deploy.sh 认这个词) */
    public static final String UP_TEXT = "UP";

    /** 参数校验兜底 detail (两处 @ExceptionHandler 同句) */
    public static final String ERR_VALIDATION = "参数校验失败";
    /** 参数类型不匹配 detail 模板 (GlobalExceptionHandler, %s = 参数名) */
    public static final String ERR_TYPE_MISMATCH = "参数 %s 数字格式不正确";
    /** 缺参 detail 模板 (GlobalExceptionHandler, %s = 参数名) */
    public static final String ERR_PARAM_MISSING = "缺少参数 %s";

    /** API 路径前缀 (写端点键形状校验) */
    public static final String API_PREFIX = "/api/";
    /** API 拦截路径通配 (写闸注册) */
    public static final String API_PATTERN = "/api/**";
    /** 日志格式 (GlobalExceptionHandler) */
    public static final String LOG_BIZ_ERROR = "biz error code={} message={}";
    public static final String LOG_BAD_REQUEST = "bad request: {}";
    public static final String LOG_TOO_LARGE = "upload too large: {}";
    public static final String LOG_UNHANDLED = "unhandled exception";
    /** 校验 detail 拼接 (字段名 + 空格 + 消息) */
    public static final String SEP_SPACE = " ";

    private WebConstants() {
    }
}
