package com.jc.oa.common.permission;

import java.util.List;

/**
 * 写闸消费的用户有效功能点全集。
 *
 * <p>两套点并轨成一份: 功能点树 can (sys_field_data 载体, 批 2 已进 {@link RoleView#points})
 * ∪ 若依 perms (sys_role_menu → sys_menu.perms, 现存 sysadmin 域 9 端点挂在上面)。
 * 不并轨的后果是同一点两处判定迟早判出两个结果 —— SRC visibleKeys 戒律的本仓版。</p>
 *
 * <p>为什么是接口: 点集要查 sys_user_role/sys_role_menu, {@code ..service..} 层不允许被
 * common 包直接依赖 (ArchUnit 分层门禁), 实现落在 auth 域, 与 {@link RoleViewSource} 同套路数。</p>
 */
public interface UserPointsSource {

    /** 用户的有效功能点全集 (两套并轨去重); userId 为 null 时返回空集 */
    List<String> pointsOf(Long userId);

    /** 持某功能点的全部启用账号 (通知受众解析用; 无持有者返回空集) */
    List<Long> holdersOf(String point);
}
