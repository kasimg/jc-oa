package com.jc.oa.kbfile.service;

import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.entity.KbDirEntity;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 目录解锁会话态单源 (2026-12-17 根目录密码追加): 解锁记录挂当前 HttpSession 自定义属性
 * (Spring Session JDBC 把可序列化属性落 spring_session_attributes BYTEA); 值 =
 * Map&lt;Long,Grant&gt; rootId → 解锁令牌 (解锁账号 userId + 当时 password_hash 快照) ——
 * 盲审 P1: 绑定账号后同会话换号登录不会继承解锁; 密码被改/清后哈希不等自动回锁。
 * 无请求上下文/无会话/坏值 → 空表 (fail-closed 按未解锁判)。
 * 取 request 照 OpLogAspect 先例 (RequestContextHolder → ServletRequestAttributes)。
 */
@Component
public class KbDirUnlockStore {

    /** 会话解锁令牌: 解锁账号 + 当时密码哈希快照 (JDK 序列化入 Spring Session JDBC) */
    public record Grant(Long userId, String hash) implements Serializable {

        private static final long serialVersionUID = 1L;
    }

    /** 会话是否仍对该根解锁: 令牌须同时匹配当前登录账号与 root 当前哈希 (换号/改清密码即失效) */
    public boolean isUnlocked(KbDirEntity root) {
        if (root == null || root.getPasswordHash() == null) {
            return true;
        }
        Grant grant = grantedMap(session(false)).get(root.getId());
        if (grant == null) {
            return false;
        }
        Long uid = ActorUtils.idOrNull();
        return uid != null && uid.equals(grant.userId()) && Objects.equals(root.getPasswordHash(), grant.hash());
    }

    /** 解锁通过后登记: 新 Map 落会话属性 (不原地改已有 Map, 避序列化竞态); 无登录账号不登记 */
    public void grant(KbDirEntity root) {
        Long uid = ActorUtils.idOrNull();
        if (root == null || root.getPasswordHash() == null || uid == null) {
            return;
        }
        HttpSession session = session(true);
        if (session == null) {
            return;
        }
        Map<Long, Grant> next = new LinkedHashMap<>(grantedMap(session));
        next.put(root.getId(), new Grant(uid, root.getPasswordHash()));
        session.setAttribute(KbFileConstants.SESSION_UNLOCK_ATTR, next);
    }

    /** 会话内解锁表 (无会话/坏值 → 空表) */
    private Map<Long, Grant> grantedMap(HttpSession session) {
        if (session == null) {
            return Map.of();
        }
        Object raw = session.getAttribute(KbFileConstants.SESSION_UNLOCK_ATTR);
        if (!(raw instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<Long, Grant> out = new LinkedHashMap<>();
        map.forEach((k, v) -> {
            if (k instanceof Long id && v instanceof Grant g) {
                out.put(id, g);
            }
        });
        return out;
    }

    private HttpSession session(boolean create) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest().getSession(create);
        }
        return null;
    }
}