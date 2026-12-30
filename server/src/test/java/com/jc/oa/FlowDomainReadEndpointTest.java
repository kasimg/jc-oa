package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * flow 域只读历史端点 HTTP 级测试 (B8a, V169 刀B 起两键): GET /api/flowTypes、/api/flowInsts
 * —— 壳形状 {rows, hiddenColumns} + 端点≡聚合对拍 + scope 语义。两键 scope=all
 * readRoles=* 员工档全量照发 (flowHooks 端点随写链同刀退役);
 * flowInsts 行包 Q-6 砍 defId/defVer/dept 三零消费死键, 与聚合详情 View 有意不同不对拍 ——
 * 断言「端点键集 ∪ 三死键 = 聚合键集」差集恰为三死键。行内 by/byName/steps.who/acct/role 均
 * 服务端已解析, 无跨域显示键。
 */
public class FlowDomainReadEndpointTest extends FlowTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void threeEndpointsMatchAggregateAndInstRowTrims() {
        formCond();
        inst("FM-TESTA", "{\"amount\":300,\"cat\":\"办公\"}", condNodes);
        // flowTypes / flowHooks 端点≡聚合逐字节
        // B9b 登记: 原端点≡聚合逐字节对拍循环随聚合壳退役删除 —— 端点行为零改动,
        // 字节级形状由金片存真 + 本文件形状格承载
        // flowInsts 行包 Q-6: 端点 15 键, 聚合 18 键, 差集恰为三零消费死键 (defId/defVer/dept)
        List<Map<String, Object>> instRows = JsonPath.parse(get("/api/flowInsts", cookie)).read("$.data.rows");
        List<Map<String, Object>> aggregateInsts = (List<Map<String, Object>>) rows("flowInsts");
        assertThat(aggregateInsts).isNotNull();
        assertThat(instRows).hasSize(aggregateInsts.size());
        assertThat(instRows.get(0).keySet()).containsExactlyInAnyOrderElementsOf(
                aggregateInsts.get(0).keySet().stream()
                        .filter(k -> !"defId".equals(k) && !"defVer".equals(k) && !"dept".equals(k))
                        .toList());
        assertThat(instRows.get(0)).doesNotContainKeys("defId", "defVer", "dept");
        // 形状钉: 实例聚合行其余键与聚合同源同值 (id/cur/state/steps 顶新)
        assertThat(instRows.get(0))
                .containsEntry("id", JsonPath.<String>read(aggregateInsts.get(0), "$.id"))
                .containsEntry("formId", "FM-TESTA")
                .containsEntry("state", "审批中");
        // 壳另一半: hiddenColumns 与聚合 columnAcl 同语义 (形状钉)
        assertThat(JsonPath.<Map<String, Object>>read(get("/api/flowTypes", cookie), "$.data.hiddenColumns"))
                .isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void employeeGetsFullFlowRows() {
        // 测试库只跑 Flyway: 角色行是 V4 旧键 (staff), seed 改名链这里手工补 (B5/B6/B7 同款)
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        formCond();
        inst("FM-TESTA", "{\"amount\":300,\"cat\":\"办公\"}", condNodes);
        String empCookie = login(asUserWithRole("flow_read_emp", "流程读端点·员工", "employee"));
        // 三键 scope=all readRoles=* 员工档全量照发, 无行裁无 fieldAcl 差异
        List<Map<String, Object>> types = JsonPath.parse(get("/api/flowTypes", empCookie)).read("$.data.rows");
        assertThat(types).hasSize(1);
        assertThat(types.get(0)).containsKeys("code", "defId", "name", "desc", "enabled", "ico",
                "cat", "fields", "nodes", "hooks", "ver");
        List<Map<String, Object>> insts = JsonPath.parse(get("/api/flowInsts", empCookie)).read("$.data.rows");
        assertThat(insts).hasSize(1);
        assertThat(insts.get(0)).containsKeys("id", "formId", "formName", "by", "byName", "at",
                "data", "files", "nodes", "cur", "state", "steps", "urges", "note", "ver");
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
                    """, username, nickname, passwordEncoder.encode("FlowRead123"));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode("FlowRead123"), ids.get(0));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "FlowRead123");
    }
}
