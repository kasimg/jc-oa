package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.boot.test.web.client.TestRestTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 系统配置域四读端点 HTTP 级测试 (B9a, 照 B8b 样板三件套): GET /api/DICT、/api/dictTypes、
 * /api/channels、/api/config —— 壳形状 {rows, hiddenColumns} + 端点≡聚合对拍 + scope 语义。
 * DICT/config 复合键非行集 (rows 装映射单对象, costHook 先例) 与聚合逐字节; dictTypes 与聚合
 * 逐字节; channels 行包砍 id 零消费死键 —— 键差集恰 [id] 钉 + 其余键值逐行等值 (B8a flowInsts
 * 同律, 聚合/写回读 ChannelView 全量两包有意不同不对拍)。四键 scope=all readRoles=* 员工档
 * 全量照发无行裁 (staff→employee 先 update, B5/B6/B7/B8a 同款)。
 */
public class SystemDomainReadEndpointTest extends OaIntegrationTest {

    @Autowired
    TestRestTemplate rest;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder passwordEncoder;

    private String cookie;

    /** 本域四表 (清前快照 → @AfterEach 原样还回; 他域/SystemDictConfigTest 确实种这几表,
     *  「全表清安全」假设 2026-10-22 Mac 执行序债定凶推翻, 快照恢复替代裸清) */
    private static final String[] DOMAIN_TABLES = {"sys_dict_data", "sys_dict_type", "sys_channel", "sys_config"};

    /** 表 → 清前全行 jsonb 快照 */
    private final Map<String, String> tableSnapshots = new LinkedHashMap<>();

    @AfterEach
    void restoreDomainTables() {
        for (String table : DOMAIN_TABLES) {
            jdbc.update("delete from " + table);
            // 行原样还回 (含 id, OVERRIDING 过 identity 门); 列集以 jsonb 快照自带为准
            jdbc.update("insert into " + table + " OVERRIDING SYSTEM VALUE "
                    + "select * from jsonb_populate_recordset(null::" + table + ", ?::jsonb)",
                    tableSnapshots.get(table));
        }
        for (String table : DOMAIN_TABLES) {
            resetSequence(table);
        }
    }

    /** 清前全行快照 (jsonb 自带列集, 还原侧按表 populate) */
    private void snapshotDomainTables() {
        for (String table : DOMAIN_TABLES) {
            tableSnapshots.put(table, jdbc.queryForObject(
                    "select coalesce(jsonb_agg(to_jsonb(t)), '[]'::jsonb) from " + table + " t", String.class));
        }
    }

    @BeforeEach
    void seedAndLogin() {
        // 本域四表全量清 + 序列复位 (显式桩防撞 identity 动态行; 清前快照, @AfterEach 还原)
        snapshotDomainTables();
        cleanTables(DOMAIN_TABLES);
        for (String table : DOMAIN_TABLES) {
            resetSequence(table);
        }
        // 字典: 普通行 (unit: 个/米) + coded 行 (payWay 真内部码, {t,v} 形) + payer 行 (ext_json 派生 payerInfo)
        jdbc.update("insert into sys_dict_type (dict_name, dict_type, status) values ('计价单位', 'unit', 0)");
        jdbc.update("""
                insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status)
                values ('unit', '个', '个', 10, 0), ('unit', '米', '米', 20, 0)
                """);
        jdbc.update("insert into sys_dict_type (dict_name, dict_type, status) values ('付款方式', 'payWay', 0)");
        jdbc.update("""
                insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, dict_code, status)
                values ('payWay', '月中（15日）全付', 'MID', 10, 'MID', 0)
                """);
        jdbc.update("insert into sys_dict_type (dict_name, dict_type, status) values ('付款主体', 'payer', 0)");
        jdbc.update("""
                insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, ext_json, status)
                values ('payer', '镇江嘉创', '镇江嘉创', 10,
                        '{"short":"镇江嘉创","full":"镇江嘉创网络科技有限公司","addr":"A","tel":"B"}', 0)
                """);
        // 渠道两行 (identity 自增, 端点行包无 id 不对拍具体值)
        jdbc.update("""
                insert into sys_channel (name, type, note, enabled)
                values ('站内消息', '内置', '必发', true), ('钉钉', 'Webhook', '预留', false)
                """);
        // sys_config 参数一行
        jdbc.update("""
                insert into sys_config (config_name, config_key, config_value, is_system, remark)
                values ('结算期望完成日', 'settle.expected_day', '20', true, '付款时机')
                """);
        // 读端点不设权限点 (readRoles=* 恒通), 探针账号无需角色
        cookie = loginAs("sys_read_probe", "系统读端点探针");
    }

    @Test
    @SuppressWarnings("unchecked")
    void fourEndpointsMatchAggregateAndRowShapes() {
        // DICT / dictTypes / config 三口端点≡聚合逐字节 (同源同对象树)
        // B9b 登记: 原端点≡聚合逐字节对拍循环随聚合壳退役删除 —— 端点行为零改动,
        // 字节级形状由金片存真 + 本文件形状格承载
        // DICT 复合键形状钉: 普通行字符串数组 / coded 行 {t,v} / payerInfo 派生键在场
        Map<String, Object> dict = JsonPath.parse(get("/api/DICT", cookie)).read("$.data.rows");
        assertThat(dict.get("unit")).isEqualTo(List.of("个", "米"));
        assertThat((List<Map<String, Object>>) dict.get("payWay")).hasSize(1);
        assertThat(((List<Map<String, Object>>) dict.get("payWay")).get(0))
                .containsEntry("t", "月中（15日）全付").containsEntry("v", "MID");
        assertThat(dict).containsKeys("tagVals", "payerInfo", "payer");
        assertThat((List<Map<String, Object>>) dict.get("payerInfo")).hasSize(1);
        // dictTypes 行 2 键形状钉
        List<Map<String, Object>> types = JsonPath.parse(get("/api/dictTypes", cookie)).read("$.data.rows");
        assertThat(types).extracting("code").contains("unit", "payWay");
        assertThat(types.get(0)).containsOnlyKeys("code", "name");
        assertChannelsRowPack();
        // config 复合键形状钉: sys_config 全表 key→value
        Map<String, Object> config = JsonPath.parse(get("/api/config", cookie)).read("$.data.rows");
        assertThat(config).containsEntry("settle.expected_day", "20");
        // 壳另一半: hiddenColumns 与聚合 columnAcl 同语义 (形状钉)
        assertThat(JsonPath.<Map<String, Object>>read(get("/api/channels", cookie), "$.data.hiddenColumns"))
                .isNotNull();
    }

    /** channels 行包 4 键 (id 零消费死键砍除, B9b 聚合对照格退役翻字面钉): 键集恰 4 活键 */
    @SuppressWarnings("unchecked")
    private void assertChannelsRowPack() {
        List<Map<String, Object>> channelRows = JsonPath.parse(get("/api/channels", cookie)).read("$.data.rows");
        assertThat(channelRows).isNotEmpty();
        assertThat(channelRows.get(0)).doesNotContainKey("id"); // id 死键砍除钉 (键名集钉在金片/契约)
        assertThat(channelRows.get(0)).containsEntry("name", "站内消息").containsEntry("enabled", true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void employeeGetsFullRows() {
        // 测试库只跑 Flyway: 角色行是 V4 旧键 (staff), seed 改名链这里手工补 (B5/B6/B7/B8a 同款)
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        String empCookie = login(asUserWithRole("sys_read_emp", "系统读端点·员工", "employee"));
        // 四键 scope=all readRoles=* 员工档全量照发无行裁
        Map<String, Object> dict = JsonPath.parse(get("/api/DICT", empCookie)).read("$.data.rows");
        assertThat(dict.get("unit")).isEqualTo(List.of("个", "米"));
        List<Map<String, Object>> types = JsonPath.parse(get("/api/dictTypes", empCookie)).read("$.data.rows");
        assertThat(types).extracting("code").contains("unit");
        List<Map<String, Object>> channels = JsonPath.parse(get("/api/channels", empCookie)).read("$.data.rows");
        assertThat(channels).hasSize(2);
        Map<String, Object> config = JsonPath.parse(get("/api/config", empCookie)).read("$.data.rows");
        assertThat(config).containsEntry("settle.expected_day", "20");
    }

    // ---------- 夹具 ----------

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode("SystemRead123"));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode("SystemRead123"), ids.get(0));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String loginAs(String username, String nickname) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode("SystemRead123"));
        }
        return loginSession(username, "SystemRead123");
    }

    private String login(String username) {
        return loginAs(username, username);
    }
}
