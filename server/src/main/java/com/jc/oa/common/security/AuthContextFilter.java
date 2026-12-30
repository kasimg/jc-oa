package com.jc.oa.common.security;

import com.jc.oa.common.base.OperatorHolder;
import com.jc.oa.common.permission.RoleViewHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 操作人上下文填充 (工程细化 §1.3: 操作人从 Session 取, 禁前端传)。
 * 必须注册在 SecurityConfig 之后 (AuthorizationFilter 后), 保证 SecurityContext 已就绪。
 */
@Component
@RequiredArgsConstructor
public class AuthContextFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginPrincipal principal) {
            OperatorHolder.set(principal.userId());
        }
        // 入口防御清: 非请求线程 (系统线程) 若曾调 current() 会残留记忆化视图, 不许带进本请求
        RoleViewHolder.clear();
        try {
            filterChain.doFilter(request, response);
        } finally {
            OperatorHolder.clear();
            // RoleView 请求级记忆化与操作人上下文同生命周期: 漏清 = 线程池复用串身份
            RoleViewHolder.clear();
        }
    }
}
