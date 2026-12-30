package com.jc.oa.hros.payroll;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.audit.OpLogWriter;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.common.web.ApiResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 保密区接口只读/访问点守卫 (V333): 路径前缀 /api/payroll-confidential/**
 * 全部要求当前会话持有 payrollConf.view (admin 基线由 PointGate 恒通)。
 * 未授权 403 + 留痕, 与 WriteGateInterceptor 同形; 写端点另由 WriteGate 校验 payrollConf.* 写点。
 */
@Component
@RequiredArgsConstructor
public class PayrollConfidentialGuardInterceptor implements HandlerInterceptor {

    private static final Object[] NO_ARGS = {};

    private final PointGate gate;
    private final ObjectMapper objectMapper;
    private final OpLogWriter opLog;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
            Object handler) throws IOException {
        if (!gate.holds(PayrollConfidentialConstants.CONFIDENTIAL_VIEW_POINT)) {
            String uri = request.getRequestURI();
            opLog.record(request, uri, NO_ARGS, false, CommonErrorCode.FORBIDDEN.code(), 0);
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            objectMapper.writeValue(response.getWriter(), ApiResult.fail(CommonErrorCode.FORBIDDEN));
            return false;
        }
        return true;
    }
}