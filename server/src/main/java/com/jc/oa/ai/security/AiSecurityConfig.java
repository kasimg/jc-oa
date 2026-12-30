package com.jc.oa.ai.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.common.security.AuthContextFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;

/**
 * AI 独立安全链 (第二张 SecurityFilterChain, @Order(1)): 只匹配 /api/ai/v1/**,
 * 无状态、不读不建会话; 凭证只认 Bearer 密钥 (AiBearerFilter)。
 * 既有会话链 (SecurityConfig) 零改动, 两链路径不重叠。
 */
@Configuration
@Order(1)
@RequiredArgsConstructor
public class AiSecurityConfig {

    private final ObjectMapper objectMapper;
    private final AiBearerFilter aiBearerFilter;
    private final AuthContextFilter authContextFilter;

    @Bean
    @Order(1)
    public SecurityFilterChain aiSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher(AiConstants.API_PREFIX + "/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(
                        new RequestAttributeSecurityContextRepository()))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((request, response, e) ->
                                writeError(response, HttpStatus.UNAUTHORIZED, AiErrorCode.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, e) ->
                                writeError(response, HttpStatus.FORBIDDEN, AiErrorCode.FORBIDDEN)))
                .addFilterBefore(aiBearerFilter, AnonymousAuthenticationFilter.class)
                .addFilterAfter(authContextFilter, AiBearerFilter.class);
        return http.build();
    }

    private void writeError(HttpServletResponse response, HttpStatus status, AiErrorCode errorCode)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), AiResult.fail(AiStatusEnum.FORBIDDEN,
                errorCode.code(), errorCode.message(), false));
    }

    /** 会话 Cookie 隔离挂在主 servlet 链: 顺序须早于 Spring Session 过滤器 (HIGHEST_PRECEDENCE + 50) */
    @Bean
    public FilterRegistrationBean<AiCookieIsolationFilter> aiCookieIsolationFilterRegistration() {
        var reg = new FilterRegistrationBean<>(new AiCookieIsolationFilter());
        reg.addUrlPatterns(AiConstants.API_PREFIX + "/*");
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return reg;
    }

    /** filter 已在 AI 安全链内注册, 禁 Boot 再挂主 servlet 链一次 (双重执行) */
    @Bean
    public FilterRegistrationBean<AiBearerFilter> aiBearerFilterRegistration(AiBearerFilter filter) {
        var reg = new FilterRegistrationBean<>(filter);
        reg.setEnabled(false);
        return reg;
    }
}
