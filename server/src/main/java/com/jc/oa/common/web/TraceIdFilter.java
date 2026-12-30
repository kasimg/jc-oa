package com.jc.oa.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 全局 MDC traceId (技术栈规范 §2.7 配套-2): 优先取上游 X-Trace-Id, 否则生成 8 位短 id;
 * 写回响应头供 .http/前端/日志 三方对账。
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@Component
public class TraceIdFilter extends OncePerRequestFilter {

    /** 字面量单源 {@link WebConstants} (同名转发保既有引用零改) */
    public static final String HEADER = WebConstants.TRACE_HEADER;
    public static final String MDC_KEY = WebConstants.MDC_KEY;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader(HEADER);
        String traceId = (header != null && !header.isBlank())
                ? header
                : UUID.randomUUID().toString().substring(0, 8);
        MDC.put(MDC_KEY, traceId);
        response.setHeader(HEADER, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }
}
