package com.jc.oa.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;
import com.jc.oa.common.security.SecurityConstants;

/**
 * 会话建立/刷新入口 (技术栈规范 §2.1: Spring Security + Session Cookie)。
 * 登录成功与改密成功后调用 establish, 将 LoginPrincipal 写入 Spring Session
 * (session fixation 由 changeSessionId 默认策略防护)。
 */
@Component
@RequiredArgsConstructor
public class SecuritySessionService {

    private final SecurityContextRepository securityContextRepository =
            new HttpSessionSecurityContextRepository();

    public void establish(HttpServletRequest request, HttpServletResponse response,
            LoginPrincipal principal) {
        var token = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority(SecurityConstants.ROLE_USER)));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(token);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }

    /** 登出: 清上下文 + 失效 session (会话即时生效, §2.1) */
    public void clear(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    /** 当前主体 (未登录返回 null); 提取单源 {@link ActorUtils} */
    public LoginPrincipal current() {
        return ActorUtils.principal();
    }
}
