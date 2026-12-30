package com.jc.oa.common.permission;

/**
 * {@link RoleView} 的取数口。
 *
 * <p>为什么是接口: 角色解析要查 sys_role/sys_field_data, 而 {@code ..service..} 层不允许被
 * common 包直接依赖 (ArchUnit 分层门禁)。实现落在 auth 域 (RoleViewService),
 * (原聚合 contributor 集合注入同款套路, 聚合壳已随 B9b 退役)。</p>
 */
public interface RoleViewSource {

    /** 当前会话身份的角色视图; 未登录或无角色返回「无角色」视图 (roleKey 空串), 不返回 null */
    RoleView current();
}
