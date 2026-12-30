package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D1 项目推进逐边细闸 (按钮权限刀1, 2026-10-18): 粗闸 @RequiresPoint 五点 any-of 保留,
 * 细闸按 to 收成唯一点 —— 仅持 accept 的 pm 会话推到已验收 (to=2) 放行、推到已收款
 * (to=5) 拒 PRJ-0023; admin 基线恒通 (PointGate 内置, 冒烟账号路径)。
 * 配置粒度=按边 (act:status.* 五勾选项)、闸粒度=按端点的粒度错位修正当 (任务计划 §一)。
 */
public class ProjectEdgeGateD1Test extends ProjectTestSupport {

    @Test
    void pmWithAcceptOnlyAdvancesOwnEdgeAndIsStoppedAtPaid() {
        // pm 载体只挂 accept 一点 (与 seed auth.sql roleId=3 同形); base=pm → scope=mine,
        // 项目 pm 列指到该账号昵称过 requireTouchable
        seedPmCarrier(List.of("act:status.accept"));
        String pmUser = asUserWithRole("d1_pm", "D1项目经理");
        insertProject("D1-ADV-1", "细闸验收项目", 1, null);
        jdbc.update("update prj_project set pm = ? where code = ?", "D1项目经理", "D1-ADV-1");
        // to=2 (已验收) 持有 accept → 放行
        Map<String, Object> ok = read(postAs(pmUser, "/api/project/advance",
                Map.of("id", "D1-ADV-1", "detail", "验收通过")), "$.data", Map.class);
        assertThat(ok).containsEntry("state", "已验收");
        // to=5 (已收款) 只持 accept → PRJ-0023, 库值不动
        insertProject("D1-ADV-2", "细闸收款项目", 4, null);
        jdbc.update("update prj_project set pm = ? where code = ?", "D1项目经理", "D1-ADV-2");
        assertThat(read(postAs(pmUser, "/api/project/advance", Map.of("id", "D1-ADV-2", "detail", "x")),
                "$.code", String.class)).isEqualTo("PRJ-0023");
        assertThat(projectRow("D1-ADV-2")).containsEntry("state", "已开票");
    }

    @Test
    void adminBaselineStillPassesEveryEdge() {
        insertProject("D1-ADV-3", "细闸管理员项目", 4, null);
        // 冒烟账号 = admin 基线 (基类 grantAdminRole), 树点无也恒通
        Map<String, Object> ok = read(post("/api/project/advance",
                Map.of("id", "D1-ADV-3", "detail", "收款确认")), "$.data", Map.class);
        assertThat(ok).containsEntry("state", "已收款");
    }

    // ---------- 夹具 ----------

    /** pm 角色载体 (migration-only 测试库无 seed 载体; delete+insert 强控不依赖他类遗留) */
    private void seedPmCarrier(List<String> acts) {
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = 'pm')");
        String points = acts.stream().map(a -> "\"" + a + "\"").reduce((a, b) -> a + "," + b).orElse("");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, ('{"base":"pm","points":[%s]}'::jsonb)
                from sys_role r where r.role_key = 'pm'
                """.formatted(points));
    }

    /** 现建账号挂 pm 角色, 回用户名 (SettleNodeGateD2Test 同款) */
    private String asUserWithRole(String username, String nickname) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode(SMOKE_PASSWORD));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = 'pm'", Long.class);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    /** 指定账号会话的 POST (业务失败恒 200, 断言交给 envelope code) */
    private String postAs(String username, String path, Object body) {
        HttpHeaders headers = cookieHeader(loginSession(username, SMOKE_PASSWORD));
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
