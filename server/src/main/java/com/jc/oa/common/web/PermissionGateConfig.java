package com.jc.oa.common.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.audit.OpLogWriter;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.PointGate;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 写闸注册 : {@link WriteGateInterceptor} 挂 /api/**,
 * 判定对象 = HandlerMethod 上的四种写映射 (policy 里查不到的写映射 fail-closed 403, 见拦截器头注)。
 */
@Configuration
@RequiredArgsConstructor
public class PermissionGateConfig implements WebMvcConfigurer {

    private final PermissionPolicy policy;
    private final PointGate pointGate;
    private final ObjectMapper objectMapper;
    private final OpLogWriter opLogWriter;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new WriteGateInterceptor(policy, pointGate, objectMapper, opLogWriter))
                .addPathPatterns(WebConstants.API_PATTERN);
    }
}
