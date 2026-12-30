package com.jc.oa;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 甲闸刀集成测试造数 (Flyway-only 临时库, 载体形状照 V161/seed 同款): 甲闸持点者 (rpg_actor 持
 * 甲三点, 形状即矩阵拉平后的总经办) + 空载体靶角色 (rpg_target) + 挂 employee 预置的无点账号。
 * 幂等复位防残留; 不建员工桥 (role-points 不经 hros 域)。
 */
final class RolePointsGateSeed {

    static final String PASS = "TestOnly123";
    static final String[] USERS = {"rpg_holder", "rpg_nobody"};
    static final String[] ROLES = {"rpg_actor", "rpg_target"};

    private RolePointsGateSeed() {
    }

    static void run(JdbcTemplate jdbc, PasswordEncoder encoder) {
        clean(jdbc);
        seedUsers(jdbc, encoder);
        seedRoles(jdbc);
    }

    /** 复位: 专有前缀行定向清 (rpg_ 前缀), 不触他测试数据 */
    private static void clean(JdbcTemplate jdbc) {
        String userList = quoted(USERS);
        String roleList = quoted(ROLES);
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username in (" + userList + "))");
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key in (" + roleList + "))");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key in (" + roleList + "))");
        jdbc.update("delete from sys_role where role_key in (" + roleList + ")");
        jdbc.update("delete from sys_user where username in (" + userList + ")");
    }

    /** 账号 (must_change_password=false 免首登拦业务口) */
    private static void seedUsers(JdbcTemplate jdbc, PasswordEncoder encoder) {
        for (String[] one : new String[][]{
                {"rpg_holder", "甲闸持点者"}, {"rpg_nobody", "无点账号"}}) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                                          must_change_password, created_at, updated_at)
                    values (?, ?, 0, 0, ?, false, now(), now())
                    """, one[0], one[1], encoder.encode(PASS));
        }
    }

    /**
     * 角色 + 载体 + 若依索引轨 (照 SysadminRoleService.grantIndex 保存链双轨齐全):
     * actor 持甲三点 (menu:sysadmin/page:sysadmin/act:role, 矩阵总经办列原文);
     * target 空载体 = ±diff 留痕的净靶; nobody 挂 employee 预置 (不持 role/assign 任一点)。
     */
    private static void seedRoles(JdbcTemplate jdbc) {
        role(jdbc, "rpg_actor", "测试甲闸角色",
                "{\"base\":\"employee\",\"points\":[\"menu:sysadmin\",\"page:sysadmin\",\"act:role\"]}");
        role(jdbc, "rpg_target", "测试甲闸靶角色", "{\"base\":\"employee\",\"points\":[]}");
        grantIndex(jdbc, "rpg_actor", "menu:sysadmin", "page:sysadmin", "act:role");
        bind(jdbc, "rpg_holder", "rpg_actor");
        bind(jdbc, "rpg_nobody", "employee");
    }

    private static void role(JdbcTemplate jdbc, String key, String name, String carrier) {
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset, "
                        + "created_at, updated_at) values (?, ?, 900, 5, 0, false, now(), now())",
                name, key);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data, created_at, updated_at) "
                + "select 'sysadmin.role', id, ?::jsonb, now(), now() from sys_role "
                + "where role_key = ? and deleted = false", carrier, key);
    }

    private static void grantIndex(JdbcTemplate jdbc, String roleKey, String... perms) {
        jdbc.update("insert into sys_role_menu (role_id, menu_id) "
                + "select r.id, m.id from sys_role r, sys_menu m "
                + "where r.role_key = ? and r.deleted = false and m.perms in (" + quoted(perms) + ") "
                + "on conflict (role_id, menu_id) do nothing", roleKey);
    }

    private static void bind(JdbcTemplate jdbc, String username, String roleKey) {
        jdbc.update("insert into sys_user_role (user_id, role_id) "
                + "select u.id, r.id from sys_user u, sys_role r "
                + "where u.username = ? and r.role_key = ? and not u.deleted and not r.deleted",
                username, roleKey);
    }

    private static String quoted(String[] values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append('\'').append(values[i]).append('\'');
        }
        return sb.toString();
    }
}
