package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/**
 * 规章制度分配规则/读面 HTTP 级测试 (2026-12-22): 角色维度动态判定与 AND 语义、
 * 上传人姓名/当前部门回显、分配选项读键 (启用角色 + 用户直接角色映射)。
 */
public class KbFileAssignRuleTest extends KbFileAssignTestSupport {

    @Test
    void roleDimensionDynamicDirectEnabledAndAndSemantics() {
        String rel = plantDiskFile("dddddddddddd_role.pdf");
        String id = createBy(upCookie, rel);
        assertThat(code(postAssign(upCookie, Map.of("id", id, "roleIds", List.of(roleId)))))
                .isEqualTo("OK");
        // 角色单独维度: 直接挂载该启用角色即可命中 (含无员工档), 无角色者拒
        assertThat(download(roleOnlyCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(code(download(outCookie, rel).getBody())).isEqualTo("AUTH-403");
        // AND: 配部门基地运营部 + 角色 → 须在部门子树 (常州) 且直接有该角色
        String bothRel = plantDiskFile("eeeeeeeeeeee_and.pdf");
        String bothId = createBy(upCookie, bothRel);
        assertThat(code(postAssign(upCookie, Map.of("id", bothId,
                "deptIds", List.of(baseopsDept), "roleIds", List.of(roleId))))).isEqualTo("OK");
        assertThat(download(bothCookie, bothRel).getBody()).contains("KB-FAKE");
        assertThat(code(download(czCookie, bothRel).getBody())).isEqualTo("AUTH-403");
        assertThat(code(download(roleOnlyCookie, bothRel).getBody())).isEqualTo("AUTH-403");
        assertThat(code(download(techCookie, bothRel).getBody())).isEqualTo("AUTH-403");
        // 列表裁行同口径: 仅双方命中者在列表里看见
        assertThat(visibleIds(bothCookie)).contains(bothId);
        assertThat(visibleIds(roleOnlyCookie)).doesNotContain(bothId);
    }

    @Test
    void readRowsCarryUploaderNameAndCurrentDept() {
        String cookie = userInDept("kb_assign_deptup", "部门上传人", baseopsDept, "business");
        String id = createBy(cookie, null);
        String body = exchange(adminCookie, HttpMethod.GET, "/api/kbfiles").getBody();
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.read(body, "$.data.rows");
        Map<String, Object> row = rows.stream()
                .filter(r -> id.equals(String.valueOf(r.get("id")))).findFirst().orElseThrow();
        assertThat(row.get("createdByName")).isEqualTo("部门上传人");
        assertThat(String.valueOf(row.get("createdByDeptId"))).isEqualTo(String.valueOf(baseopsDept));
        assertThat(row.get("createdByDeptName")).isEqualTo("基地运营部");
        // 无部门上传人: deptName 空串
        String noDeptId = createBy(upCookie, null);
        String body2 = exchange(adminCookie, HttpMethod.GET, "/api/kbfiles").getBody();
        Map<String, Object> row2 = JsonPath.<List<Map<String, Object>>>read(body2, "$.data.rows")
                .stream().filter(r -> noDeptId.equals(String.valueOf(r.get("id"))))
                .findFirst().orElseThrow();
        assertThat(row2.get("createdByDeptName")).isEqualTo("");
    }

    @Test
    void assignOptionsServeEnabledRolesAndDirectRoleMembers() {
        String body = exchange(outCookie, HttpMethod.GET, "/api/kbfile/assign-options").getBody();
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> roles = JsonPath.read(body, "$.data.rows.roles");
        assertThat(roles.stream().map(r -> String.valueOf(r.get("id"))).toList())
                .contains(String.valueOf(roleId));
        List<Map<String, Object>> members = JsonPath.read(body, "$.data.rows.members");
        Map<String, Object> outMember = members.stream()
                .filter(m -> String.valueOf(outUserId).equals(String.valueOf(m.get("userId"))))
                .findFirst().orElseThrow();
        assertThat(String.valueOf(outMember.get("roleIds"))).contains(String.valueOf(
                jdbc.queryForObject("select id from sys_role where role_key = 'kbaout'", Long.class)));
    }
}