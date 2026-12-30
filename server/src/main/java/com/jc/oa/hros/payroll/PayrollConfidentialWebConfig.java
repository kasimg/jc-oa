package com.jc.oa.hros.payroll;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 保密区接口访问点守卫注册 (V333, 挂 /api/payroll-confidential 前缀全部端点) */
@Configuration
@RequiredArgsConstructor
public class PayrollConfidentialWebConfig implements WebMvcConfigurer {

    private final PayrollConfidentialGuardInterceptor guardInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(guardInterceptor)
                .addPathPatterns(PayrollZoneFilter.CONFIDENTIAL_API_PREFIX,
                        PayrollZoneFilter.CONFIDENTIAL_API_PREFIX + "/**");
    }
}