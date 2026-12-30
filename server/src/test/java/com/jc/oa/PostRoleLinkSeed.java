package com.jc.oa;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 刀2 岗位→角色联动集成测试造数 (Flyway-only 临时库): prl_ops (admin 基线操作员, 联动链
 * 无独立闸走它) + prl_holder/prl_nobody (维护写闸闸链) + prl_emp/prl_emp2 (联动靶账号)
 * + 三岗位 (A→role_a / B→role_b 直插映射, C 无映射) + 两员工 (甲有账号挂 post_a,
 * 乙无账号挂 post_a) + 停用角色 (SYS-0120 红线靶)。幂等复位防残留。
 */
final class PostRoleLinkSeed {

    static final String PASS = "TestOnly123";
    static final String[] USERS = {"prl_ops", "prl_holder", "prl_nobody", "prl_emp", "prl_emp2"};
    static final String[] ROLES = {"prl_role_a", "prl_role_b", "prl_role_old", "prl_role_off",
            "prl_role_holder"};
    static final String POST_A_NO = "PRL-POST-A";
    static final String POST_B_NO = "PRL-POST-B";
    static final String POST_C_NO = "PRL-POST-C";

    private PostRoleLinkSeed() {
    }

    static void run(JdbcTemplate jdbc, PasswordEncoder encoder) {
        clean(jdbc);
        // 角色 id 抬过 127 (Long 缓存上限), 钉住审计日志角色名按数值比较而非引用比较
        jdbc.execute("select setval(pg_get_serial_sequence('sys_role', 'id'), "
                + "greatest(coalesce((select max(id) from sys_role), 0), 1000))");
        seedUsers(jdbc, encoder);
        seedRoles(jdbc);
        seedPositionsAndMap(jdbc);
        seedEmployees(jdbc);
    }

    /** 复位: 专有前缀行定向清 (prl_ 前缀), 不触他测试数据 */
    private static void clean(JdbcTemplate jdbc) {
        String userList = quoted(USERS);
        String roleList = quoted(ROLES);
        jdbc.update("delete from sys_post_role where post_id in (select id from hros_position "
                + "where job_title_number in ('" + POST_A_NO + "','" + POST_B_NO + "','" + POST_C_NO + "'))");
        jdbc.update("delete from hros_employee where emp_name in ('测试联动员工甲','测试联动员工乙')");
        jdbc.update("delete from hros_position_history where job_title_id in "
                + "(select id from hros_position where job_title_number in "
                + "('" + POST_A_NO + "','" + POST_B_NO + "','" + POST_C_NO + "'))");
        jdbc.update("delete from hros_position where job_title_number in "
                + "('" + POST_A_NO + "','" + POST_B_NO + "','" + POST_C_NO + "')");
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username in (" + userList + "))");
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key in (" + roleList + "))");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key in (" + roleList + "))");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.account' and biz_id in "
                + "(select id from sys_user where username in (" + userList + "))");
        jdbc.update("delete from sys_role where role_key in (" + roleList + ")");
        jdbc.update("delete from sys_user where username in (" + userList + ")");
    }

    private static void seedUsers(JdbcTemplate jdbc, PasswordEncoder encoder) {
        for (String[] one : new String[][]{
                {"prl_ops", "联动操作员"}, {"prl_holder", "映射持点者"}, {"prl_nobody", "无点账号"},
                {"prl_emp", "联动靶账号"}, {"prl_emp2", "绑号靶账号"}}) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                                          must_change_password, created_at, updated_at)
                    values (?, ?, 0, 0, ?, false, now(), now())
                    """, one[0], one[1], encoder.encode(PASS));
        }
    }

    /**
     * 角色全走载体轨 (employee 基线); ops 绑 admin 预置 = admin 基线写闸恒过;
     * holder 持维护树点 (双轨照刀1: 载体 + grantIndex); nobody 挂 employee 预置无点。
     * prl_role_off 停用 (status=1) = SYS-0120 红线靶; admin 预置 (V4 is_preset) = SYS-0119 靶。
     */
    private static void seedRoles(JdbcTemplate jdbc) {
        role(jdbc, "prl_role_a", "测试联动角色A", "{\"base\":\"employee\",\"points\":[]}", 0);
        role(jdbc, "prl_role_b", "测试联动角色B", "{\"base\":\"employee\",\"points\":[]}", 0);
        role(jdbc, "prl_role_old", "测试联动旧角色", "{\"base\":\"employee\",\"points\":[]}", 0);
        role(jdbc, "prl_role_off", "测试联动停用角色", "{\"base\":\"employee\",\"points\":[]}", 1);
        role(jdbc, "prl_role_holder", "测试联动持点角色",
                "{\"base\":\"employee\",\"points\":[\"menu:hrorg\",\"page:hrorg\","
                        + "\"act:org.position.role\"]}", 0);
        grantIndex(jdbc, "prl_role_holder", "menu:hrorg", "page:hrorg", "act:org.position.role");
        bind(jdbc, "prl_ops", "admin");
        bind(jdbc, "prl_holder", "prl_role_holder");
        bind(jdbc, "prl_nobody", "employee");
    }

    /** 若依索引轨 (照 SysadminRoleService.grantIndex 双轨齐全) */
    private static void grantIndex(JdbcTemplate jdbc, String roleKey, String... perms) {
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < perms.length; i++) {
            if (i > 0) {
                list.append(',');
            }
            list.append('\'').append(perms[i]).append('\'');
        }
        jdbc.update("insert into sys_role_menu (role_id, menu_id) "
                + "select r.id, m.id from sys_role r, sys_menu m "
                + "where r.role_key = ? and r.deleted = false and m.perms in (" + list + ") "
                + "on conflict (role_id, menu_id) do nothing", roleKey);
    }

    /** 三岗位 + 两条直插映射 (A→a, B→b); C 无映射 = 联动「保持现状」腿靶 */
    private static void seedPositionsAndMap(JdbcTemplate jdbc) {
        for (String[] one : new String[][]{{"测试联动岗位A", POST_A_NO},
                {"测试联动岗位B", POST_B_NO}, {"测试联动无映射岗", POST_C_NO}}) {
            jdbc.update("""
                    insert into hros_position (name, job_title_number, status, open_date,
                                               created_at, updated_at)
                    values (?, ?, 1, current_date, now(), now())
                    """, one[0], one[1]);
        }
        jdbc.update("""
                insert into sys_post_role (post_id, role_id, created_at, updated_at)
                select p.id, r.id, now(), now() from hros_position p, sys_role r
                where p.job_title_number = ? and r.role_key = 'prl_role_a'
                """, POST_A_NO);
        jdbc.update("""
                insert into sys_post_role (post_id, role_id, created_at, updated_at)
                select p.id, r.id, now(), now() from hros_position p, sys_role r
                where p.job_title_number = ? and r.role_key = 'prl_role_b'
                """, POST_B_NO);
    }

    /** 员工甲: 有账号 (prl_emp) 挂岗位A, 初始角色 prl_role_old; 员工乙: 无账号挂岗位A */
    private static void seedEmployees(JdbcTemplate jdbc) {
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, position_id, sys_user_id,
                                           work_status, created_at, updated_at)
                select 'PRL-001', '测试联动员工甲', 1, p.id, u.id, 1, now(), now()
                  from hros_position p, sys_user u
                 where p.job_title_number = ? and u.username = 'prl_emp'
                """, POST_A_NO);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, position_id, work_status,
                                           created_at, updated_at)
                select 'PRL-002', '测试联动员工乙', 2, p.id, 1, now(), now()
                  from hros_position p where p.job_title_number = ?
                """, POST_A_NO);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = 'prl_emp' and r.role_key = 'prl_role_old'
                """);
    }

    private static void role(JdbcTemplate jdbc, String key, String name, String carrier, int status) {
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset, "
                        + "created_at, updated_at) values (?, ?, 900, 5, ?, false, now(), now())",
                name, key, status);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data, created_at, updated_at) "
                + "select 'sysadmin.role', id, ?::jsonb, now(), now() from sys_role "
                + "where role_key = ? and deleted = false", carrier, key);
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
