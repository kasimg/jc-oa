package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * F7/F8 钉死 (2026-11-01 考勤缺陷修复刀): 员工档案登录账号绑定/解绑/候选三口
 * (人事编辑点); 默认数据域档随角色基线 (F7, 建号链路单测性质用 SQL 直证)。
 */
class PersonnelAccountBindFlowTest extends AttendanceTestSupport {

    private long freshAccountUserId() {
        account(null); // 造一个未挂员工的账号 (id 取最新 att% 账号, 造数名唯一)
        return jdbc.queryForObject(
                "select id from sys_user where id = (select max(id) from sys_user where username like 'att%')",
                Long.class);
    }

    private String candidateList() {
        return get("/api/personnel/employee/account/candidates");
    }

    @Test
    @DisplayName("F8 绑定/解绑全链: 候选含未关联账号 → 绑定 → 他人再绑拒 PER-1114 → 解绑幂等")
    void bindUnbindFlow() {
        long emp = employee(null);
        long userId = freshAccountUserId();
        assertThat((List<?>) JsonPath.parse(candidateList())
                .read("$..rows[?(@.id == " + userId + ")]", List.class)).isNotEmpty();
        assertOk(post("/api/personnel/employee/account/bind",
                Map.of("employeeId", emp, "userId", userId)));
        assertThat(jdbc.queryForObject("select sys_user_id from hros_employee where id = ?",
                Long.class, emp)).isEqualTo(userId);
        long other = employee(null);
        assertThat(code(post("/api/personnel/employee/account/bind",
                Map.of("employeeId", other, "userId", userId)))).isEqualTo("PER-1114");
        assertOk(post("/api/personnel/employee/account/unbind", Map.of("employeeId", emp)));
        assertThat(jdbc.queryForObject("select sys_user_id from hros_employee where id = ?",
                Long.class, emp)).isNull();
        assertOk(post("/api/personnel/employee/account/unbind", Map.of("employeeId", emp)));
    }

    @Test
    @DisplayName("F8 闸: 供应商/停用账号拒 PER-1113; 员工查无拒 PER-1115")
    void bindGates() {
        long emp = employee(null);
        long userId = freshAccountUserId();
        assertThat(code(post("/api/personnel/employee/account/bind",
                Map.of("employeeId", 999999999L, "userId", userId)))).isEqualTo("PER-1115");
        jdbc.update("update sys_user set status = 1 where id = ?", userId);
        assertThat(code(post("/api/personnel/employee/account/bind",
                Map.of("employeeId", emp, "userId", userId)))).isEqualTo("PER-1113");
        jdbc.update("update sys_user set status = 0, user_type = 1 where id = ?", userId);
        assertThat(code(post("/api/personnel/employee/account/bind",
                Map.of("employeeId", emp, "userId", userId)))).isEqualTo("PER-1113");
    }

    @Test
    @DisplayName("F7 建号默认数据域: 建号接口给 approval_staff (员工基线 mine) 的账号默认档 5 仅个人")
    void createdAccountDefaultsOwnScope() {
        String user = uniq("f7acct").replace("-", "");
        String resp = post("/api/sysadmin/user-create", Map.of(
                "user", user, "name", uniq("F7账号"), "role", "approval_staff",
                "password", "F7Account123", "mustChangePwd", false));
        assertOk(resp);
        long userId = Long.parseLong(JsonPath.parse(resp).read("$.data.id", String.class));
        assertThat(jdbc.queryForObject("select data_scope from sys_user where id = ?",
                Integer.class, userId)).isEqualTo(5);
    }
}
