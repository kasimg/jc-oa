package com.jc.oa.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.common.web.ApiResult;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.nio.charset.StandardCharsets;

/**
 * 首登强制改密拦截 (工程细化 §11.4): must_change_password=true 时, 除 /api/auth/**、
 * /api/ping 与门户匿名前置端点 (PORTAL_ANON_PATHS, 精确匹配) 外一律 403,
 * 直至本人改密成功 (改密后 AuthController 刷新 session 主体)。
 */
@Component
@RequiredArgsConstructor
public class MustChangePasswordFilter extends OncePerRequestFilter {

    /** 门户匿名前置端点精确匹配集 (须 equals, 不能放宽成前缀 —— /api/portal/ 下业务端点照拦) */
    private static final Set<String> PORTAL_ANON_PATH_SET = Set.of(SecurityConstants.PORTAL_ANON_PATHS);

    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() != null
                && SecurityContextHolder.getContext().getAuthentication()
                        .getPrincipal() instanceof LoginPrincipal principal
                && principal.mustChangePassword()
                && !request.getRequestURI().startsWith(SecurityConstants.AUTH_PREFIX)
                && !request.getRequestURI().equals(SecurityConstants.PING_PATH)
                && !PORTAL_ANON_PATH_SET.contains(request.getRequestURI())) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            objectMapper.writeValue(response.getWriter(),
                    ApiResult.fail(CommonErrorCode.FORBIDDEN, SecurityConstants.MUST_CHANGE_PASSWORD_TEXT));
            return;
        }
        filterChain.doFilter(request, response);
    }
}
