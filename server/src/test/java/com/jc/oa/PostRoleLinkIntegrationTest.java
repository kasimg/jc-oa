package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 刀2 岗位→角色联动 (2026-11-01) 真 HTTP 链: 维护写闸 (act:org.position.role can 形,
 * 仅管理员+总经办持有) + 校验红线 (预置 SYS-0119/停用 SYS-0120) + 联动换绑五钩
 * (异动确认/花名册编辑/绑号带角色) + 无映射保持现状 + ±diff 双落
 * (sys_oper_log + sysadmin.account 载体 logs)。有序串行: 腿间共享岗位/员工状态。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class PostRoleLinkIntegrationTest extends OaIntegrationTest {

    @Autowired
    TestRestTemplate rest;

    @Autowired
    PasswordEncoder passwordEncoder;

    private String opsCookie;

    private String holderCookie;

    private String nobodyCookie;

    @BeforeAll
    void setup() {
        PostRoleLinkSeed.run(jdbc, passwordEncoder);
        opsCookie = login("prl_ops");
        holderCookie = login("prl_holder");
        nobodyCookie = login("prl_nobody");
    }

    /** 维护闸正例: 持点者给无映射岗位 C 存角色 A → 200 + 回显 + 授权面行 + 岗位 history 行 */
    @Test
    @Order(1)
    void holderSavesMappingAndLogsLand() {
        long floor = operLogFloor();
        Long postC = postId(PostRoleLinkSeed.POST_C_NO);
        var ok = post(holderCookie, "/api/org/position/role",
                "{\"positionId\":" + postC + ",\"roleKey\":\"prl_role_a\"}");
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        assertThat(ok.getBody()).contains("\"code\":\"OK\"").contains("测试联动角色A");
        var row = jdbc.queryForMap(
                "select business_type, oper_param from sys_oper_log where request_url = ? "
                        + "and id > ? order by id desc limit 1",
                "/api/org/position/role", floor);
        assertThat(row.get("business_type")).isEqualTo(4);
        assertThat(String.valueOf(row.get("oper_param")))
                .contains("对应角色·测试联动无映射岗").contains("测试联动角色A");
        String history = jdbc.queryForObject(
                "select content from hros_position_history where job_title_id = ? "
                        + "order by id desc limit 1", String.class, postC);
        assertThat(history).contains("映射持点者").contains("测试联动角色A");
    }

    /** 红线两条: 预置角色 (V4 admin is_preset) SYS-0119 / 停用角色 SYS-0120, 业务错 body.code 上屏 */
    @Test
    @Order(2)
    void presetAndDisabledRolesAreRejected() {
        Long postC = postId(PostRoleLinkSeed.POST_C_NO);
        var preset = post(holderCookie, "/api/org/position/role",
                "{\"positionId\":" + postC + ",\"roleKey\":\"admin\"}");
        assertThat(preset.getStatusCode().value()).isEqualTo(200); // 业务错走 body.code (GlobalExceptionHandler 口径)
        assertThat(preset.getBody()).contains("SYS-0119");
        var disabled = post(holderCookie, "/api/org/position/role",
                "{\"positionId\":" + postC + ",\"roleKey\":\"prl_role_off\"}");
        assertThat(disabled.getBody()).contains("SYS-0120");
    }

    /** 清映射腿: roleKey 空 = 清, 回显折空串 + 授权面行 (to 空侧) */
    @Test
    @Order(3)
    void clearingMappingLogsEmptySide() {
        long floor = operLogFloor();
        Long postC = postId(PostRoleLinkSeed.POST_C_NO);
        var ok = post(holderCookie, "/api/org/position/role",
                "{\"positionId\":" + postC + ",\"roleKey\":null}");
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        assertThat(ok.getBody()).contains("\"postRoleName\":\"\"");
        String param = jdbc.queryForObject(
                "select oper_param from sys_oper_log where request_url = ? and id > ? "
                        + "order by id desc limit 1", String.class,
                "/api/org/position/role", floor);
        assertThat(param).contains("对应角色·测试联动无映射岗").contains("测试联动角色A");
    }

    /** 闸负例: 无点账号 403 (AUTH-403), 域留痕面零行 */
    @Test
    @Order(4)
    void nobodyGets403() {
        long floor = operLogFloor();
        Long postC = postId(PostRoleLinkSeed.POST_C_NO);
        var denied = post(nobodyCookie, "/api/org/position/role",
                "{\"positionId\":" + postC + ",\"roleKey\":\"prl_role_a\"}");
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");
        Long rows = jdbc.queryForObject(
                "select count(*) from sys_oper_log where request_url = ? and id > ?",
                Long.class, "/api/org/position/role", floor);
        assertThat(rows).isZero();
    }

    /** 异动联动腿: apply A→B + confirm → 账号角色换 B, ±diff 双落 (oper_log + 载体 logs) */
    @Test
    @Order(5)
    void transferConfirmRebindsByNewPost() {
        long floor = operLogFloor();
        Long empId = employeeId("PRL-001");
        Long postB = postId(PostRoleLinkSeed.POST_B_NO);
        var apply = post(opsCookie, "/api/personnel/transfer/apply", "{\"employeeId\":\"" + empId
                + "\",\"taskType\":1,\"newPositionId\":\"" + postB
                + "\",\"effectiveDate\":\"2026-11-01\",\"changeReason\":\"刀2联动腿\"}");
        assertThat(apply.getStatusCode().value()).isEqualTo(200);
        Long slipId = jdbc.queryForObject(
                "select id from hros_employee_transfer where employee_id = ? "
                        + "and status = 0 and deleted = false", Long.class, empId);
        var confirm = post(opsCookie, "/api/personnel/transfer/confirm",
                "{\"id\":\"" + slipId + "\"}");
        assertThat(confirm.getStatusCode().value()).isEqualTo(200);
        assertThat(boundRoleKey("prl_emp")).isEqualTo("prl_role_b");
        String param = jdbc.queryForObject(
                "select oper_param from sys_oper_log where request_url like "
                        + "'/api/sysadmin/users/%' and id > ? order by id desc limit 1",
                String.class, floor);
        assertThat(param).contains("角色·岗位联动(异动单 TR")
                .contains("测试联动旧角色").contains("测试联动角色B");
        String logs = carrierLogs("prl_emp");
        assertThat(logs).contains("角色·岗位联动(异动单 TR")
                .contains("测试联动旧角色").contains("测试联动角色B");
    }

    /** 无映射腿: 调到岗位 C (无映射) → 角色保持 A, 联动零行 (同角色幂等) */
    @Test
    @Order(6)
    void unmappedPostKeepsCurrentRole() {
        long floor = operLogFloor();
        Long empId = employeeId("PRL-001");
        Long postC = postId(PostRoleLinkSeed.POST_C_NO);
        applyAndConfirm(empId, postC);
        assertThat(boundRoleKey("prl_emp")).isEqualTo("prl_role_b"); // 保持现状 (B 未被回收)
        Long rows = jdbc.queryForObject(
                "select count(*) from sys_oper_log where request_url like "
                        + "'/api/sysadmin/users/%' and id > ?", Long.class, floor);
        assertThat(rows).isZero();
    }

    /** 花名册编辑腿: 直改 job_title_id B→A → 换回 A (来源词「花名册编辑」) */
    @Test
    @Order(7)
    void rosterEditRebindsByNewPost() {
        long floor = operLogFloor();
        Long empId = employeeId("PRL-001");
        Long postA = postId(PostRoleLinkSeed.POST_A_NO);
        var ok = exchange(opsCookie, HttpMethod.PUT, "/api/personnel/employee/update",
                "{\"id\":\"" + empId + "\",\"job_title_id\":\"" + postA + "\"}");
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        assertThat(boundRoleKey("prl_emp")).isEqualTo("prl_role_a");
        String param = jdbc.queryForObject(
                "select oper_param from sys_oper_log where request_url like "
                        + "'/api/sysadmin/users/%' and id > ? order by id desc limit 1",
                String.class, floor);
        assertThat(param).contains("角色·岗位联动(花名册编辑)")
                .contains("测试联动角色B").contains("测试联动角色A");
    }

    /** 绑号带角色腿: 无账号员工乙挂岗位 A → bind → 账号按岗位带上角色 A */
    @Test
    @Order(8)
    void accountBindCarriesPostRole() {
        Long emp2Id = employeeId("PRL-002");
        Long emp2UserId = jdbc.queryForObject(
                "select id from sys_user where username = 'prl_emp2'", Long.class);
        var ok = post(opsCookie, "/api/personnel/employee/account/bind",
                "{\"employeeId\":" + emp2Id + ",\"userId\":" + emp2UserId + "}");
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        assertThat(boundRoleKey("prl_emp2")).isEqualTo("prl_role_a");
    }

    // ---------- helpers ----------

    private void applyAndConfirm(Long empId, Long postB) {
        var apply = post(opsCookie, "/api/personnel/transfer/apply", "{\"employeeId\":\"" + empId
                + "\",\"taskType\":1,\"newPositionId\":\"" + postB
                + "\",\"effectiveDate\":\"2026-11-01\",\"changeReason\":\"刀2联动腿\"}");
        assertThat(apply.getStatusCode().value()).isEqualTo(200);
        Long slipId = jdbc.queryForObject(
                "select id from hros_employee_transfer where employee_id = ? "
                        + "and status = 0 and deleted = false", Long.class, empId);
        var confirm = post(opsCookie, "/api/personnel/transfer/confirm",
                "{\"id\":\"" + slipId + "\"}");
        assertThat(confirm.getStatusCode().value()).isEqualTo(200);
    }

    private Long postId(String number) {
        return jdbc.queryForObject(
                "select id from hros_position where job_title_number = ? and deleted = false",
                Long.class, number);
    }

    private Long roleId(String roleKey) {
        return jdbc.queryForObject(
                "select id from sys_role where role_key = ? and deleted = false",
                Long.class, roleKey);
    }

    private Long employeeId(String empNo) {
        return jdbc.queryForObject(
                "select id from hros_employee where emp_no = ? and deleted = false",
                Long.class, empNo);
    }

    /** 账号当前绑定角色 key (单行) */
    private String boundRoleKey(String username) {
        return jdbc.queryForObject("""
                select r.role_key from sys_user_role ur
                  join sys_user u on u.id = ur.user_id and u.username = ?
                  join sys_role r on r.id = ur.role_id
                """, String.class, username);
    }

    /** 载体 logs (sysadmin.account) 全文 */
    private String carrierLogs(String username) {
        return jdbc.queryForObject("""
                select fd.data::text from sys_field_data fd
                  join sys_user u on u.id = fd.biz_id and u.username = ?
                 where fd.biz_object = 'sysadmin.account'
                """, String.class, username);
    }

    private long operLogFloor() {
        return jdbc.queryForObject("select coalesce(max(id), 0) from sys_oper_log", Long.class);
    }

    private String login(String username) {
        return loginSession(username, PostRoleLinkSeed.PASS);
    }

    private ResponseEntity<String> post(String cookie, String url, String body) {
        return exchange(cookie, HttpMethod.POST, url, body);
    }

    private ResponseEntity<String> exchange(String cookie, HttpMethod method, String url,
            String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookie);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.exchange(url, method, new HttpEntity<>(body, headers), String.class);
    }
}
