package com.jc.oa.ai.security;

import com.jc.oa.ai.AiConstants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * AI 口会话 Cookie 隔离: 仅 /api/ai/v1/**, 在 Spring Session 过滤器前抹掉请求里的 SESSION
 * Cookie 并剥离响应 Set-Cookie; 不续期会话, 不动 Bearer 认人与 OA 会话链。
 */
public class AiCookieIsolationFilter extends OncePerRequestFilter {

    private static final String SESSION_COOKIE = "SESSION";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(AiConstants.API_PREFIX + "/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        filterChain.doFilter(new CookieStrippedRequest(request),
                new SetCookieStrippedResponse(response));
    }

    /** 请求侧: 只保留非 SESSION Cookie (getCookies 与 Cookie 头双路屏蔽) */
    private static final class CookieStrippedRequest extends HttpServletRequestWrapper {

        CookieStrippedRequest(HttpServletRequest request) {
            super(request);
        }

        @Override
        public Cookie[] getCookies() {
            Cookie[] cookies = super.getCookies();
            if (cookies == null) {
                return null;
            }
            List<Cookie> kept = new ArrayList<>();
            for (Cookie cookie : cookies) {
                if (!SESSION_COOKIE.equals(cookie.getName())) {
                    kept.add(cookie);
                }
            }
            return kept.toArray(Cookie[]::new);
        }

        @Override
        public String getHeader(String name) {
            String value = super.getHeader(name);
            return HttpHeaders.COOKIE.equalsIgnoreCase(name) ? stripSessionPairs(value) : value;
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            Enumeration<String> values = super.getHeaders(name);
            if (!HttpHeaders.COOKIE.equalsIgnoreCase(name) || values == null) {
                return values;
            }
            List<String> kept = new ArrayList<>();
            while (values.hasMoreElements()) {
                String stripped = stripSessionPairs(values.nextElement());
                if (stripped != null) {
                    kept.add(stripped);
                }
            }
            return Collections.enumeration(kept);
        }

        private static String stripSessionPairs(String cookieHeader) {
            if (cookieHeader == null) {
                return null;
            }
            List<String> kept = new ArrayList<>();
            for (String pair : cookieHeader.split(";")) {
                String trimmed = pair.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                int eq = trimmed.indexOf('=');
                String name = eq < 0 ? trimmed : trimmed.substring(0, eq).trim();
                if (!SESSION_COOKIE.equals(name)) {
                    kept.add(trimmed);
                }
            }
            return kept.isEmpty() ? null : String.join("; ", kept);
        }
    }

    /** 响应侧: 丢弃所有 Set-Cookie (头与 Cookie 两种写法) */
    private static final class SetCookieStrippedResponse extends HttpServletResponseWrapper {

        SetCookieStrippedResponse(HttpServletResponse response) {
            super(response);
        }

        @Override
        public void addHeader(String name, String value) {
            if (!HttpHeaders.SET_COOKIE.equalsIgnoreCase(name)) {
                super.addHeader(name, value);
            }
        }

        @Override
        public void setHeader(String name, String value) {
            if (!HttpHeaders.SET_COOKIE.equalsIgnoreCase(name)) {
                super.setHeader(name, value);
            }
        }

        @Override
        public void addCookie(Cookie cookie) {
            // AI 口不输出会话 Cookie
        }
    }
}
