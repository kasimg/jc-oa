package com.jc.oa.ai.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.security.SecurityConstants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * AI Bearer 认证过滤器: 只认 /api/ai/v1/** 的 Authorization Bearer 密钥, 不读 Cookie 会话。
 * 形不合/查无 → 401 AI-0001; 须先改初始密码 → 403 AI-0002; 通过则置安全上下文与请求属性。
 */
@Component
@RequiredArgsConstructor
public class AiBearerFilter extends OncePerRequestFilter {

    private static final Pattern RAW_KEY_PATTERN = Pattern.compile(AiConstants.RAW_KEY_SHAPE);

    private final AiKeySource aiKeySource;
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(AiConstants.API_PREFIX + "/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String rawKey = rawKeyOf(request.getHeader(AiConstants.HEADER_AUTHORIZATION));
        AiKeyPrincipal keyPrincipal = rawKey == null ? null : aiKeySource.authenticate(rawKey);
        if (keyPrincipal == null) {
            writeError(response, HttpStatus.UNAUTHORIZED, AiErrorCode.UNAUTHORIZED);
            return;
        }
        if (keyPrincipal.principal().mustChangePassword()) {
            writeError(response, HttpStatus.FORBIDDEN, AiErrorCode.MUST_CHANGE_PASSWORD);
            return;
        }
        LoginPrincipal principal = keyPrincipal.principal();
        var token = new UsernamePasswordAuthenticationToken(principal, null,
                List.of(new SimpleGrantedAuthority(SecurityConstants.ROLE_USER)));
        SecurityContextHolder.getContext().setAuthentication(token);
        request.setAttribute(AiConstants.ATTR_KEY_PRINCIPAL, keyPrincipal);
        try {
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** 取合法 Bearer 明文; 缺失/前缀不符/形状不合 → null */
    private static String rawKeyOf(String header) {
        if (header == null || !header.startsWith(AiConstants.BEARER_PREFIX)) {
            return null;
        }
        String rawKey = header.substring(AiConstants.BEARER_PREFIX.length());
        return RAW_KEY_PATTERN.matcher(rawKey).matches() ? rawKey : null;
    }

    private void writeError(HttpServletResponse response, HttpStatus status, AiErrorCode errorCode)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), AiResult.fail(AiStatusEnum.FORBIDDEN,
                errorCode.code(), errorCode.message(), false));
    }
}
