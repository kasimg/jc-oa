package com.jc.oa.ai.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * AI 口 404/405 信封解析器 (先于 GlobalExceptionHandler 组合解析器执行): 仅 /api/ai/v1/** 命中,
 * 路由不存在 → 404 AI-0014, 方法不支持 → 405 AI-0015; 其余前缀返回 null 交回既有 OA 信封链.
 * 不进 GlobalExceptionHandler: common 共享层反向依赖 ai 域会破 ArchUnit 域间无环 (总纲 4b).
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class AiRouteExceptionHandler implements HandlerExceptionResolver {

    private final ObjectMapper objectMapper;

    @Override
    public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response,
            Object handler, Exception ex) {
        HttpStatus status = statusOf(ex);
        if (status == null || !request.getRequestURI().startsWith(AiConstants.API_PREFIX + "/")) {
            return null;
        }
        AiErrorCode code = status == HttpStatus.NOT_FOUND
                ? AiErrorCode.API_NOT_FOUND : AiErrorCode.METHOD_NOT_ALLOWED;
        write(response, status, code);
        return new ModelAndView();
    }

    /** 只认两个路由级异常, 其余交回后面的解析器 */
    private static HttpStatus statusOf(Exception ex) {
        if (ex instanceof NoResourceFoundException) {
            return HttpStatus.NOT_FOUND;
        }
        return ex instanceof HttpRequestMethodNotSupportedException
                ? HttpStatus.METHOD_NOT_ALLOWED : null;
    }

    /** 信封 traceId 取 MDC, 响应头 X-Trace-Id 由 TraceIdFilter 写回 */
    private void write(HttpServletResponse response, HttpStatus status, AiErrorCode code) {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        try {
            objectMapper.writeValue(response.getWriter(), AiResult.fail(AiStatusEnum.NEEDS_INPUT,
                    code.code(), code.message(), false));
        } catch (IOException e) {
            log.error("AI 口 404/405 信封回写失败", e);
        }
    }
}
