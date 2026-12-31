package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 报销域读端点 HTTP 级测试 (B8b, 照 B8a 样板三件套): GET /api/reimbursements —— 壳形状
 * {rows, hiddenColumns} + 行包键差集钉 + Q-C projName 形状钉 + scope=mine 行裁语义。
 * 行包 = {@code ReimbursementsRowView} 16 活键 (Q-6 砍 account/rdCat/rdProj 三零消费死键),
 * 聚合/写回读 = ReimRowView 详情 View 全量, 两包有意不同不对拍 (B5 ArReceivableRowView 同律)。
 */
public class ReimDomainReadEndpointTest extends ReimTestSupport {

    /** 行包相对详情 View 恰砍三死键 (前端全仓零读: account=申请人登录名仅写回读口径, rd 两栏随裁剪死) */
    private static final Set<String> DEAD_KEYS = Set.of("account", "rdCat", "rdProj");

    /** scope=mine 用唯一 PM 名 (D2): 共享 SMOKE_NAME 若被别家项目行借用, 可见集即被撑胖; 唯一名掐断 */
    private static final String EMP_PM_NAME = "报销读端点·员工档PM";

    @Test
    void rowPackKeysAndProjNameShape() {
        long prjId = insertProject(9681L, "PRJ-RD8B", "报销读端点·测试项目");
        try {
            insertReim(96801L, "BXM-RD8B-01", 4, 1, SMOKE_NAME, "读端点·挂项目档", prjId, null, null, 1);
            insertReim(96802L, "BXM-RD8B-02", 4, 1, SMOKE_NAME, "读端点·悬空项目档", 99999L, null, null, 1);
            insertReim(96803L, "BXM-RD8B-03", 4, 2, SMOKE_NAME, "读端点·非项目档", null, null, null, 1);
            List<Map<String, Object>> rows = JsonPath.parse(get("/api/reimbursements", cookie)).read("$.data.rows");
            // 全量列表与库存量脱钩 (D2): 先跑类留下的行同库在途, 只钉自家夹具贡献的下限 (≥3)
            assertThat(rows).hasSizeGreaterThanOrEqualTo(3);
            // 行包 17 活键字面钉 (B9b: 原键差集对拍格随聚合壳退役翻字面 —— 详情 19 键 - 三死键
            // + approvalFormId 抽屉发票双读取数键)
            Set<String> ROW_PACK = Set.of(
                    "id", "ver", "person", "dept", "proj", "projName", "feeType", "amount", "state",
                    "reason", "month", "occurredOn", "attributionMonth", "payNote", "payAt", "node",
                    "logs", "invFiles", "approvalFormId");
            for (Map<String, Object> row : rows) {
                assertThat(row.keySet()).as("%s 行包键集", row.get("id")).isEqualTo(ROW_PACK);
            }
            // projName: code 命中回显名 / 悬空与空挂回空串 (wire 键独立, 紧跟 proj)
            assertThat(byId(rows, "BXM-RD8B-01")).containsEntry("projName", "报销读端点·测试项目");
            assertThat(byId(rows, "BXM-RD8B-02")).containsEntry("projName", "");
            assertThat(byId(rows, "BXM-RD8B-03")).containsEntry("projName", "");
            // 壳另一半: hiddenColumns 在场 (形状钉)
            assertThat(JsonPath.<Map<String, Object>>read(get("/api/reimbursements", cookie), "$.data.hiddenColumns"))
                    .isNotNull();
        } finally {
            jdbc.update("delete from reim_reimbursement where id in (96801, 96802, 96803)");
            jdbc.update("delete from prj_project where id = ?", prjId);
        }
    }

    @Test
    void employeeSeesOnlyRowsInVisibleProjects() {
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        long mine = insertProject(9682L, "PRJ-EMP9", "报销读端点·员工档项目");
        long other = insertProject(9683L, "PRJ-EMP9X", "报销读端点·他人项目");
        try {
            jdbc.update("update prj_project set pm = ? where id = ?", EMP_PM_NAME, mine);
            jdbc.update("update prj_project set pm = '报销读端点·他人PM' where id = ?", other);
            insertReim(96811L, "BXM-RD8B-11", 4, 1, EMP_PM_NAME, "本人发起档", mine, null, null, 1);
            insertReim(96812L, "BXM-RD8B-12", 4, 1, SMOKE_NAME, "他人发起档", other, null, null, 1);
            insertReim(96813L, "BXM-RD8B-13", 4, 2, SMOKE_NAME, "他人非项目档", null, null, null, 1);
            grantEmployeeReimMinePoint();
            String empUser = asUserWithRole("reim_read_emp", EMP_PM_NAME, "employee");
            Long empUid = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, empUser);
            jdbc.update("update reim_reimbursement set user_id = ? where id = 96811", empUid);
            String empCookie = login(empUser);
            // ADR 0027: 报销老读口已收口为 act:reim.tab.mine (按报销人 userId / 姓名兜底), 不再按关联项目裁行
            List<Map<String, Object>> rows = JsonPath.parse(get("/api/reimbursements", empCookie)).read("$.data.rows");
            assertThat(rows).extracting(r -> r.get("id"))
                    .contains("BXM-RD8B-11").doesNotContain("BXM-RD8B-12", "BXM-RD8B-13");
            assertThat(byId(rows, "BXM-RD8B-11")).containsEntry("projName", "报销读端点·员工档项目");
        } finally {
            jdbc.update("delete from reim_reimbursement where id in (96811, 96812, 96813)");
            jdbc.update("delete from prj_project where id in (?, ?)", mine, other);
        }
    }

    private void grantEmployeeReimMinePoint() {
        jdbc.update("""
                update sys_field_data f
                   set data = jsonb_set(
                       coalesce(f.data, '{}'::jsonb),
                       '{points}',
                       case
                           when jsonb_typeof(f.data -> 'points') = 'array'
                               then (f.data -> 'points') || '["act:reim.tab.mine"]'::jsonb
                           else '["act:reim.tab.mine"]'::jsonb
                       end,
                       true)
                  from sys_role r
                 where f.biz_object = 'sysadmin.role' and f.biz_id = r.id and r.role_key = 'employee'
                   and not (coalesce(f.data -> 'points', '[]'::jsonb) @> '["act:reim.tab.mine"]'::jsonb)
                """);
    }

    private Map<String, Object> byId(List<Map<String, Object>> rows, String id) {
        return rows.stream().filter(r -> id.equals(r.get("id"))).findFirst().orElseThrow();
    }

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
                    """, username, nickname, passwordEncoder.encode("ReimRead123"));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode("ReimRead123"), ids.get(0));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "ReimRead123");
    }
}
