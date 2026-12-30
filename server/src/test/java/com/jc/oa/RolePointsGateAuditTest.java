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
 * 甲闸刀 (2026-11-01) 真 HTTP 链: POST /role-points 点闸 {system:role:assign, act:role can 形
 * "role"} 任一命中 + ±diff 留痕 sys_oper_log 授权面。覆盖: 持 act:role 非 admin 基线正例
 * (写闸 bases=["admin"] 不中靠点命中)、幂等重放零留痕行、移除腿 diff 词序、无点 403。
 * 有序串行: 正例腿 (Order 1/3) 改 rpg_target 载体, 其后腿复用。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class RolePointsGateAuditTest extends OaIntegrationTest {

    @Autowired
    TestRestTemplate rest;

    @Autowired
    PasswordEncoder passwordEncoder;

    private String holderCookie;

    private String nobodyCookie;

    @BeforeAll
    void setup() {
        RolePointsGateSeed.run(jdbc, passwordEncoder);
        holderCookie = login("rpg_holder");
        nobodyCookie = login("rpg_nobody");
    }

    @Test
    @Order(1)
    void actRoleHolderSavesPointsAndDiffLogLands() {
        long operLogFloor = operLogFloor();
        var ok = post(holderCookie, pointsBody("menu:kb\",\"page:kb\",\"act:kb.edit"));
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        assertThat(ok.getBody()).contains("\"code\":\"OK\"");
        // ±diff 行: 自含角色名与 code, 授权面 (business_type 4), 新增词序 = 提交序
        var row = jdbc.queryForMap(
                "select business_type, oper_param from sys_oper_log where request_url = ? "
                        + "and id > ? order by id desc limit 1",
                "/api/sysadmin/role-points", operLogFloor);
        assertThat(row.get("business_type")).isEqualTo(4);
        String param = String.valueOf(row.get("oper_param"));
        assertThat(param).contains("权限点·测试甲闸靶角色(rpg_target)")
                .contains("新增 menu:kb、page:kb、act:kb.edit")
                .doesNotContain("移除");
    }

    @Test
    @Order(2)
    void idempotentResaveWritesNoDiffRow() {
        long operLogFloor = operLogFloor();
        var ok = post(holderCookie, pointsBody("menu:kb\",\"page:kb\",\"act:kb.edit"));
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        Long rows = jdbc.queryForObject(
                "select count(*) from sys_oper_log where request_url = ? and id > ?",
                Long.class, "/api/sysadmin/role-points", operLogFloor);
        assertThat(rows).isZero(); // 集合语义无变化 = 幂等重放不留行
    }

    @Test
    @Order(3)
    void removalLegLogsRemovedKeysInCarrierOrder() {
        long operLogFloor = operLogFloor();
        var ok = post(holderCookie, pointsBody("menu:kb"));
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        String param = jdbc.queryForObject(
                "select oper_param from sys_oper_log where request_url = ? and id > ? "
                        + "order by id desc limit 1", String.class,
                "/api/sysadmin/role-points", operLogFloor);
        // 移除词序 = 载体原序 (before 序), from/to 同行齐全
        assertThat(param).contains("移除 page:kb、act:kb.edit").doesNotContain("新增");
    }

    @Test
    @Order(4)
    void holderWithoutAnyPointGets403() {
        long operLogFloor = operLogFloor();
        var denied = post(nobodyCookie, pointsBody("menu:kb"));
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");
        // 写闸拒绝在 preHandle, sys_oper_log (域留痕面) 零行; sys_op_log FORBIDDEN 行归审计切面另表
        Long rows = jdbc.queryForObject(
                "select count(*) from sys_oper_log where request_url = ? and id > ?",
                Long.class, "/api/sysadmin/role-points", operLogFloor);
        assertThat(rows).isZero();
    }

    private long operLogFloor() {
        return jdbc.queryForObject("select coalesce(max(id), 0) from sys_oper_log", Long.class);
    }

    private String login(String username) {
        return loginSession(username, RolePointsGateSeed.PASS);
    }

    private ResponseEntity<String> post(String cookie, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookie);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.exchange("/api/sysadmin/role-points", HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
    }

    private String pointsBody(String points) {
        return "{\"code\":\"rpg_target\",\"points\":[\"" + points + "\"]}";
    }
}
