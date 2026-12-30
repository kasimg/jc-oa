package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/**
 * 规章制度下载分配 HTTP 级测试 (2026-12-22 权限改造): 单行/批量分配、未分配仅上传人/admin、
 * 维度 AND/子树/无员工档 fail-closed、清空不回全员、save 不动 assign、越权/不存在拒。
 */
public class KbFileAssignEndpointTest extends KbFileAssignTestSupport {

    @Test
    void unassignedRowOnlyVisibleToUploaderAdminAndOrphanKeepsOldSemantics() {
        String rel = plantDiskFile("aaaaaaaaaaaa_pub.pdf");
        String id = createBy(upCookie, rel);
        assertThat(download(upCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(download(adminCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(code(download(outCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(code(preview(outCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(visibleIds(outCookie)).doesNotContain(id);
        assertThat(visibleIds(upCookie)).contains(id);
        assertThat(visibleIds(adminCookie)).contains(id);
        // 孤儿 path (查无归属行) 维持登录即可读
        String orphan = plantDiskFile("bbbbbbbbbbbb_orphan.pdf");
        assertThat(download(outCookie, orphan).getBody()).contains("KB-FAKE");
    }

    @Test
    void userAndDeptDimensionsAndSubtreeFailClosed() {
        String rel = plantDiskFile("cccccccccccc_user.pdf");
        String id = createBy(upCookie, rel);
        String resp = postAssign(upCookie, Map.of("id", id, "userIds", List.of(outUserId)));
        assertThat(code(resp)).isEqualTo("OK");
        assertThat(JsonPath.<List<Object>>read(resp, "$.data.row.assign.userIds"))
                .containsExactly(String.valueOf(outUserId));
        assertThat(download(outCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(code(download(techCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(code(preview(techCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(visibleIds(outCookie)).contains(id);
        assertThat(visibleIds(techCookie)).doesNotContain(id);
        // 部门含子树 (基地运营部 ⊃ 常州); 无员工档 fail-closed
        assertThat(code(postAssign(upCookie,
                Map.of("id", id, "deptIds", List.of(baseopsDept))))).isEqualTo("OK");
        assertThat(download(czCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(code(download(techCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(code(download(noEmpCookie, rel).getBody())).isEqualTo("AUTH-403");
    }

    @Test
    void uploaderAndAdminAreExempt() {
        String rel = plantDiskFile("ffffffffffff_exempt.pdf");
        String id = createBy(upCookie, rel);
        postAssign(upCookie, Map.of("id", id, "userIds", List.of(outUserId)));
        assertThat(download(upCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(download(adminCookie, rel).getBody()).contains("KB-FAKE");
    }

    @Test
    void clearingAssignHidesFromEveryoneButUploaderAndAdmin() {
        String rel = plantDiskFile("111111111111_clear.pdf");
        String id = createBy(upCookie, rel);
        postAssign(upCookie, Map.of("id", id, "userIds", List.of(outUserId)));
        assertThat(code(download(techCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(code(postAssign(upCookie,
                Map.of("id", id, "deptIds", List.of(), "userIds", List.of(), "roleIds", List.of()))))
                .isEqualTo("OK");
        assertThat(code(download(techCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(download(upCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(download(adminCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(visibleIds(techCookie)).doesNotContain(id);
    }

    @Test
    void saveDoesNotTouchAssign() {
        String rel = plantDiskFile("222222222222_keep.pdf");
        String id = createBy(upCookie, rel);
        postAssign(upCookie, Map.of("id", id, "userIds", List.of(outUserId)));
        String edited = postSave(upCookie, Map.of("id", id, "title", "改题不改分配",
                "cat", "制度定稿", "files", jsonList(filesJsonWith(rel))));
        assertThat(code(edited)).isEqualTo("OK");
        assertThat(JsonPath.<List<Object>>read(edited, "$.data.row.assign.userIds"))
                .containsExactly(String.valueOf(outUserId));
        assertThat(code(download(techCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(download(outCookie, rel).getBody()).contains("KB-FAKE");
    }

    @Test
    void batchAssignOverwritesAndRollsBackOnMissingRow() {
        String rel1 = plantDiskFile("333333333333_b1.pdf");
        String rel2 = plantDiskFile("444444444444_b2.pdf");
        String id1 = createBy(upCookie, rel1);
        String id2 = createBy(upCookie, rel2);
        postAssign(upCookie, Map.of("id", id1, "userIds", List.of(outUserId)));
        String batch = exchange(upCookie, HttpMethod.POST, "/api/kbfile/assign/batch",
                Map.of("ids", List.of(id1, id2), "roleIds", List.of(roleId))).getBody();
        assertThat(code(batch)).isEqualTo("OK");
        List<Object> roleIdsList = JsonPath.read(batch, "$.data.rows[*].assign.roleIds");
        assertThat(roleIdsList).hasSize(2);
        assertThat(roleIdsList.toString()).contains(String.valueOf(roleId));
        assertThat(download(roleOnlyCookie, rel1).getBody()).contains("KB-FAKE");
        assertThat(download(roleOnlyCookie, rel2).getBody()).contains("KB-FAKE");
        // 覆盖旧值: id1 再改回按员工, 角色不再命中
        assertThat(code(postAssign(upCookie, Map.of("id", id1, "userIds", List.of(outUserId)))))
                .isEqualTo("OK");
        assertThat(code(download(roleOnlyCookie, rel1).getBody())).isEqualTo("AUTH-403");
        assertThat(download(outCookie, rel1).getBody()).contains("KB-FAKE");
        // 任一行不存在 → KBF-0003 整批回滚 (id1 原分配不动)
        String before = assignJson(id1);
        String bad = exchange(upCookie, HttpMethod.POST, "/api/kbfile/assign/batch",
                Map.of("ids", List.of(id1, "999999"), "roleIds", List.of(roleId))).getBody();
        assertThat(code(bad)).isEqualTo("KBF-0003");
        assertThat(assignJson(id1)).isEqualTo(before);
        // 空 ids → KBF-0003; 无 upload 点 → HTTP 403
        assertThat(code(exchange(upCookie, HttpMethod.POST, "/api/kbfile/assign/batch",
                Map.of("ids", List.of(), "roleIds", List.of(roleId))).getBody()))
                .isEqualTo("KBF-0003");
        assertThat(exchange(outCookie, HttpMethod.POST, "/api/kbfile/assign/batch",
                Map.of("ids", List.of(id1), "userIds", List.of(outUserId)))
                .getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void assignRequiresUploadPointAndLiveRow() {
        String id = createBy(upCookie, null);
        assertThat(exchange(outCookie, HttpMethod.POST, "/api/kbfile/assign",
                Map.of("id", id, "userIds", List.of(outUserId)))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(code(postAssign(upCookie,
                Map.of("id", "999999", "userIds", List.of(outUserId))))).isEqualTo("KBF-0003");
        assertThat(code(postAssign(upCookie,
                Map.of("id", " ", "userIds", List.of(outUserId))))).isEqualTo("KBF-0003");
        var bad = exchange(upCookie, HttpMethod.POST, "/api/kbfile/assign",
                Map.of("id", id, "deptIds", "不是数组"));
        assertThat(bad.getStatusCode().value()).isIn(200, 400);
        if (bad.getStatusCode().value() == 200) {
            assertThat(code(bad.getBody())).isNotEqualTo("OK");
        }
    }
}