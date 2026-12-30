package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 需求默认受理人系统设置 (系统设置 POST /api/system/demandDefaultHandlerSave):
 * 只接受启用状态的管理员账号; 修改后由 /api/config 读键回显; 非 dict 点拒; 非法目标不覆盖原值。
 */
class SystemDemandDefaultHandlerTest extends SystemApiTestSupport {

    private static final String PATH = "/api/system/demandDefaultHandlerSave";
    private static final String KEY = "demand.default_handler_id";
    private static final String TARGET_PW = "DefaultAdmin123";

    private String adminCookie;
    private long adminId;
    private long admin2Id;
    private long staffId;
    private long disabledId;

    @BeforeEach
    void setUp() {
        adminCookie = loginCookie();
        adminId = userIdOf("sys_probe");
        admin2Id = ensureUser("sdh_admin2", "默认受理管理员二", TARGET_PW);
        grantAdminRole("sdh_admin2");
        staffId = ensureUser("sdh_staff", "默认受理非管理员", TARGET_PW);
        disabledId = ensureUser("sdh_disabled", "默认受理停用管理员", TARGET_PW);
        grantAdminRole("sdh_disabled");
        jdbc.update("update sys_user set status = 1 where id = ?", disabledId);
        jdbc.update("delete from sys_config where config_key = ?", KEY);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from sys_config where config_key = ?", KEY);
        jdbc.update("update sys_user set status = 0 where id = ?", disabledId);
    }

    @Test
    @DisplayName("配置并修改默认受理人: 启用管理员落 sys_config, /api/config 读键回显")
    void savesAndModifiesEnabledAdmin() {
        JsonNode first = postJson(adminCookie, PATH, Map.of("userId", String.valueOf(adminId)));
        assertThat(first.path("code").asText()).isEqualTo("OK");
        assertThat(first.path("data").asText()).isEqualTo(String.valueOf(adminId));
        assertThat(bootstrap(adminCookie, "config").path(KEY).asText())
                .isEqualTo(String.valueOf(adminId));

        JsonNode second = postJson(adminCookie, PATH, Map.of("userId", String.valueOf(admin2Id)));
        assertThat(second.path("code").asText()).isEqualTo("OK");
        assertThat(second.path("data").asText()).isEqualTo(String.valueOf(admin2Id));
        assertThat(bootstrap(adminCookie, "config").path(KEY).asText())
                .isEqualTo(String.valueOf(admin2Id));
    }

    @Test
    @DisplayName("非法目标一律 SYS-0068 且原配置不变: 非管理员/停用管理员/不存在/非数字")
    void rejectsInvalidTargetsAndKeepsValue() {
        assertThat(postJson(adminCookie, PATH, Map.of("userId", String.valueOf(adminId)))
                .path("code").asText()).isEqualTo("OK");
        for (String bad : List.of(String.valueOf(staffId), String.valueOf(disabledId),
                "999999999", "abc")) {
            JsonNode resp = postJson(adminCookie, PATH, Map.of("userId", bad));
            assertThat(resp.path("code").asText()).as("bad=" + bad).isEqualTo("SYS-0068");
        }
        assertThat(bootstrap(adminCookie, "config").path(KEY).asText())
                .isEqualTo(String.valueOf(adminId));
    }

    @Test
    @DisplayName("写闸: 无 dict 点会话 403 AUTH-403; 空 userId 拒 COMMON-0001")
    void permissionAndBlankGuards() {
        String staffCookie = loginSession("sdh_staff", TARGET_PW);
        ResponseEntity<String> denied = rest.exchange(PATH, HttpMethod.POST,
                new HttpEntity<>(Map.of("userId", String.valueOf(adminId)),
                        cookieHeader(staffCookie)), String.class);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");
        assertThat(postJson(adminCookie, PATH, Map.of("userId", " ")).path("code").asText())
                .isEqualTo("COMMON-0001");
    }

    private long userIdOf(String username) {
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class,
                username);
    }
}
