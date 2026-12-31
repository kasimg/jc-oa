package com.jc.oa.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.common.web.ApiResult;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 安全配置 (技术栈规范 §2.1 / 工程细化 §11.5, 定案 ADR-001):
 * Session Cookie 禁 JWT; CSRF 关 (SameSite=Lax + 同源 SPA); 会话 8h 存 PG (Spring Session JDBC);
 * 凭证类错误码统一 SYS-0001, 不区分账号不存在/密码错误 (防账号枚举)。
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private static final int BCRYPT_DEFAULT_STRENGTH = 10;
    private static final int BCRYPT_MIN_STRENGTH = 4;
    private static final int BCRYPT_MAX_STRENGTH = 15;

    private final ObjectMapper objectMapper;
    private final OaProps oaProps;
    private final Environment environment;

    @Bean
    public PasswordEncoder passwordEncoder() {
        int strength = oaProps.bcryptStrength();
        if (strength < BCRYPT_MIN_STRENGTH || strength > BCRYPT_MAX_STRENGTH) {
            strength = BCRYPT_DEFAULT_STRENGTH;
        }
        return new BCryptPasswordEncoder(strength);
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
            AuthContextFilter authContextFilter,
            MustChangePasswordFilter mustChangePasswordFilter) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> {
                    // permit 名单单源 SecurityConstants.PERMIT_PATHS; OpenAPI/Swagger 仅 dev profile 放行
                    auth.requestMatchers(SecurityConstants.PERMIT_PATHS).permitAll();
                    if (environment.acceptsProfiles(Profiles.of("dev"))) {
                        auth.requestMatchers(SecurityConstants.DEV_DOC_PATHS).permitAll();
                    }
                    auth.anyRequest().authenticated();
                })
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((request, response, e) ->
                                writeEnvelope(response, HttpStatus.UNAUTHORIZED, CommonErrorCode.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, e) ->
                                writeEnvelope(response, HttpStatus.FORBIDDEN, CommonErrorCode.FORBIDDEN)))
                .securityContext(c -> c.securityContextRepository(securityContextRepository()))
                .addFilterAfter(authContextFilter, AuthorizationFilter.class)
                .addFilterAfter(mustChangePasswordFilter, AuthorizationFilter.class);
        return http.build();
    }

    private void writeEnvelope(HttpServletResponse response, HttpStatus status,
            CommonErrorCode errorCode) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), ApiResult.fail(errorCode));
    }

    /** 两个 filter 已在 security 链内注册, 禁 Boot 再挂主 servlet 链一次 (双重执行) */
    @Bean
    public FilterRegistrationBean<AuthContextFilter> authContextFilterRegistration(
            AuthContextFilter filter) {
        var reg = new FilterRegistrationBean<>(filter);
        reg.setEnabled(false);
        return reg;
    }

    @Bean
    public FilterRegistrationBean<MustChangePasswordFilter> mustChangePasswordFilterRegistration(
            MustChangePasswordFilter filter) {
        var reg = new FilterRegistrationBean<>(filter);
        reg.setEnabled(false);
        return reg;
    }
}
