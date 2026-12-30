package com.jc.oa;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

/**
 * 基地考勤与整组封账集成测试公共夹具 (ticket 02).
 */
abstract class BaseOperatingAttendanceFixture extends AttendanceTestSupport {

    protected long deptHq;
    protected long deptConf;
    protected long deptA;
    protected long deptASub;
    protected long deptANew;
    protected long deptB;

    protected long baseA;
    protected long baseB;
    protected long baseDisabled;

    protected long empA1;
    protected long empA2;
    protected long empB1;
    protected long empHq;
    protected long empConf;

    @BeforeEach
    void setupBaseAttendanceFixtures() {
        deptHq = insertDept(uniq("BO2-HQ"), 2, null);
        deptConf = ensureConfidentialRoot();
        deptA = insertDept(uniq("BO2-BASEA"), 7, deptHq);
        deptASub = insertDept(uniq("BO2-BASEA-SUB"), 2, deptA);
        deptANew = insertDept(uniq("BO2-BASEA-NEW"), 7, deptHq);
        deptB = insertDept(uniq("BO2-BASEB"), 7, deptHq);
        long deptDisabled = insertDept(uniq("BO2-BASEC"), 6, deptHq);

        baseA = insertBase(uniq("BOA"), "常州二期基地", deptA, true);
        baseB = insertBase(uniq("BOB"), "盐城二期基地", deptB, true);
        baseDisabled = insertBase(uniq("BOC"), "未启用老基地", deptDisabled, false);

        empA1 = onboard(uniq("BOA1"), "基地甲一", 0, LocalDate.of(2026, 1, 5));
        moveTo(empA1, deptASub);
        empA2 = onboard(uniq("BOA2"), "基地甲二", 0, LocalDate.of(2026, 1, 5));
        moveTo(empA2, deptA);
        empB1 = onboard(uniq("BOB1"), "基地乙一", 0, LocalDate.of(2026, 1, 5));
        moveTo(empB1, deptB);
        empHq = onboard(uniq("BOHQ"), "总部员工", 0, LocalDate.of(2026, 1, 5));
        moveTo(empHq, deptHq);
        empConf = onboard(uniq("BOCF"), "保密员工", 0, LocalDate.of(2026, 1, 5));
        moveTo(empConf, deptConf);
    }

    @AfterEach
    void cleanupBaseAttendanceFixtures() {
        jdbc.update("delete from base_user_scope_item");
        jdbc.update("delete from base_user_scope");
    }

    protected long saveBaseGroup(String prefix, long shiftId, int type, long baseId, long... empIds) {
        List<String> ids = java.util.Arrays.stream(empIds).mapToObj(String::valueOf).toList();
        String resp = post("/api/attendance/group/save", Map.of(
                "name", uniq(prefix), "shiftId", String.valueOf(shiftId), "attendanceType", type,
                "workdays", MON_TO_FRI, "baseId", String.valueOf(baseId), "employeeIds", ids));
        assertOk(resp);
        return idIn(resp);
    }

    protected long adminId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "' and deleted = false");
    }

    protected String accountWithPoints(Long empId, String roleKey, String... perms) {
        String cookie = account(empId);
        String username = empId != null
                ? jdbc.queryForObject("select username from sys_user where id = ?", String.class, userIdOf(empId))
                : jdbc.queryForObject("select username from sys_user where deleted = false order by id desc limit 1", String.class);
        upsertRolePoints(roleKey, perms);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = ? and not u.deleted and not r.deleted
                on conflict (user_id, role_id) do nothing
                """, username, roleKey);
        return cookie;
    }

    private void upsertRolePoints(String roleKey, String... perms) {
        jdbc.update("""
                insert into sys_role (name, role_key, order_num, data_scope, status, deleted)
                select ?, ?, 99, 1, 0, false where not exists (select 1 from sys_role where role_key = ?)
                """, roleKey, roleKey, roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ? and deleted = false)", roleKey);
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', id,
                       jsonb_build_object('base', 'employee', 'points', to_jsonb(string_to_array(?, ',')::text[]))
                  from sys_role where role_key = ? and deleted = false
                """, String.join(",", perms), roleKey);
        for (String perm : perms) {
            jdbc.update("""
                    insert into sys_role_menu (role_id, menu_id)
                    select r.id, m.id from sys_role r, sys_menu m
                    where r.role_key = ? and r.deleted = false and m.perms = ?
                    on conflict (role_id, menu_id) do nothing
                    """, roleKey, perm);
        }
    }

    protected int statusOfPost(String session, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, session);
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class)
                .getStatusCode().value();
    }

    protected long insertDept(String name, int category, Long parentId) {
        jdbc.update("insert into hros_department (name, category, status, parent_id) values (?, ?, 2, ?)",
                name, category, parentId);
        return idOf("select id from hros_department where name = '" + name + "' and deleted = false");
    }

    protected long ensureConfidentialRoot() {
        List<Long> ids = jdbc.queryForList(
                "select id from hros_department where deleted = false and name = '镇江保密区' order by id limit 1",
                Long.class);
        return ids.isEmpty() ? insertDept("镇江保密区", 5, null) : ids.get(0);
    }

    protected long insertBase(String code, String name, long deptId, boolean operatingEnabled) {
        jdbc.update("insert into base_info (dept_id, code, name, status, operating_enabled) values (?, ?, ?, 1, ?)",
                deptId, code, name, operatingEnabled);
        return idOf("select id from base_info where code = '" + code + "'");
    }
}
