package com.jc.oa.common.security;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaConstants.SYSTEM_NAME;

import com.jc.oa.common.web.CommonErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 会话操作人读取单源 (2026-10-12 收编): LoginPrincipal 提取此前 9 处逐字拷贝、
 * 兜底语义四型并存 (「系统」/null/EMPTY/抛 401), 收成本类一点, 调用侧按原语义选方法 —— 行为零变化。
 * {@link OperatorHolder} (ThreadLocal userId, MetaObjectHandler 填充通道) 是另一条写侧通道, 互补不互斥;
 * {@link SecuritySessionService#current()} 同源委托本类。
 */
public final class ActorUtils {

    private ActorUtils() {
    }

    /** 会话主体; 无会话/匿名 → null */
    public static LoginPrincipal principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof LoginPrincipal principal
                ? principal : null;
    }

    /** 会话主体; 无会话抛 AUTH-401 (FlowWriteService 原语义; HTTP 面由 SecurityConfig 先拦) */
    public static LoginPrincipal require() {
        LoginPrincipal principal = principal();
        if (principal == null) {
            throw CommonErrorCode.UNAUTHORIZED.of();
        }
        return principal;
    }

    /** 显示名, 无会话兜底「系统」保 NOT NULL (各域留痕原语义) */
    public static String nicknameOrSystem() {
        LoginPrincipal principal = principal();
        return principal != null ? principal.nickname() : SYSTEM_NAME;
    }

    /** 显示名, 无会话兜底空串 (RoleViewService 原语义: 空串 = 未命中信号, 上层转查库) */
    public static String nicknameOrEmpty() {
        LoginPrincipal principal = principal();
        return principal != null ? principal.nickname() : EMPTY;
    }

    /** 会话用户 id; 无会话 null → 上层兜底 (currentId 族原语义) */
    public static Long idOrNull() {
        LoginPrincipal principal = principal();
        return principal != null ? principal.userId() : null;
    }

    /** 登录名; 无会话 null (MsgQueryService.currentUsername 原语义) */
    public static String usernameOrNull() {
        LoginPrincipal principal = principal();
        return principal != null ? principal.username() : null;
    }
}
