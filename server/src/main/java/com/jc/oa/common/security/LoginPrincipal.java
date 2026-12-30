package com.jc.oa.common.security;

import java.io.Serializable;
import java.security.Principal;

/**
 * 已登录用户的安全上下文主体 (公共件 auth, §2.6-1)。
 * 存入 Spring Session (JDK 序列化入 PG), 必须可序列化; mustChangePassword 由 filter 消费 (§11.4)。
 */
public record LoginPrincipal(Long userId, String username, String nickname,
        boolean mustChangePassword) implements Serializable, Principal {

    /** Spring Session JDBC 把 authentication.getName() 写进 spring_session.principal_name varchar(100),
     *  record 默认退化 toString() 已到 103 字符爆列 (2026-10-20 S-0007 激活 500), 返 username 后恒为短账号名。 */
    @Override
    public String getName() {
        return username;
    }
}
