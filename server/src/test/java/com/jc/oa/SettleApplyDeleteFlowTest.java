package com.jc.oa;

import com.jc.oa.common.base.handler.OaJsonb;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算申请删除集成测试: 非草稿 /api/settle/delete 仅审批中与已回退可删、级联物理清理、
 * 已结算/挂在用结算单硬禁删并给出引导、草稿权限与新权限点分离、项目范围闸。
 */
public class SettleApplyDeleteFlowTest extends SettleTestSupport {

    private static final String PASSWORD = "SettleDel123";
    private long projectId;
    private long nextApplyId = 9401;

    @BeforeEach
    void seedParty() {
        insertSup(9101, "删除测供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009401' where supplier_id = 9101");
        insertSup(9102, "删除测供应商乙", "李四", "4402****9102");
        projectId = insertProject(9101, "PRJ-DEL", "删除测项目");
    }

    @Test
    @DisplayName("审批中与已回退可删: 主表/明细/留痕/阶段载体全物理消失; 已结算硬拒 STL-0066")
    void deletesEverySubmittedStateWithCascade() {
        for (int status : new int[] {1, 2, 3, 4, 6}) {
            String appCode = "SA-DEL-S" + status;
            long id = applyAt(appCode, status, null);
            String out = post("/api/settle/delete", Map.of("ids", List.of(appCode)));
            assertThat(code(out)).as("status=%d", status).isEqualTo("OK");
            assertThat(jdbc.queryForObject("select count(*) from settle_apply where id = ?",
                    Long.class, id)).as("status=%d main", status).isZero();
        }
        long settled = applyAt("SA-DEL-S5", 5, null);
        String settledOut = post("/api/settle/delete", Map.of("ids", List.of("SA-DEL-S5")));
        assertThat(code(settledOut)).isEqualTo("STL-0066");
        assertThat(message(settledOut)).contains("已结算后驳回");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where id = ?",
                Long.class, settled)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_apply", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_line where apply_id = ?",
                Long.class, settled)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_step where apply_id <> ?",
                Long.class, settled)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from sys_field_data "
                + "where biz_object = 'settle_apply_line' and biz_id <> "
                + "(select id from settle_apply_line where apply_id = ?)", Long.class, settled)).isZero();
    }

    @Test
    @DisplayName("挂在用结算单硬禁删 STL-0067 并引导先作废; 关联已退回结算单时允许删且结算单留档")
    void boundActiveBillBlockedReturnedBillAllowsDelete() {
        long a = applyAt("SA-DEL-B1", 5, "BT-DEL-001");
        long b = applyAt("SA-DEL-B2", 5, "BT-DEL-001");
        long billId = insertBill(9501, "SB-DEL-001", 9101, "删除测供应商甲", "2026-12",
                "300", "300", "0", 3, "2026-12-20", "E2-4");
        jdbc.update("insert into settle_bill_apply (bill_id, apply_id) values (?, ?)", billId, a);
        jdbc.update("insert into settle_bill_log (bill_id, action, detail, operator_name) "
                + "values (?, 'GEN', '保留日志', '测试')", billId);
        String blocked = post("/api/settle/delete", Map.of("ids", List.of("BT-DEL-001")));
        assertThat(code(blocked)).isEqualTo("STL-0067");
        assertThat(message(blocked)).contains("先作废结算单");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where id in (?, ?)",
                Long.class, a, b)).isEqualTo(2);

        // 已退回结算单不挡已回退申请删除: 关联行删、结算单与日志保留
        jdbc.update("update settle_apply set status = 6 where id in (?, ?)", a, b);
        jdbc.update("update settle_bill set status = 7 where id = ?", billId);
        String out = post("/api/settle/delete", Map.of("ids", List.of("BT-DEL-001")));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where id in (?, ?)",
                Long.class, a, b)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_apply where apply_id in (?, ?)",
                Long.class, a, b)).isZero();
        assertThat(jdbc.queryForObject("select amount::text from settle_bill where id = ?",
                String.class, billId)).isEqualTo("300.00");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_log where bill_id = ?",
                Long.class, billId)).isEqualTo(1);
    }

    @Test
    @DisplayName("新权限点目录登记 + 默认只授管理员")
    void newPointCatalogDefaultAdminOnly() {
        assertThat(jdbc.queryForObject("select count(*) from sys_menu where perms = 'act:settle.delete'",
                Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from sys_role_menu rm "
                + "join sys_role r on r.id = rm.role_id join sys_menu m on m.id = rm.menu_id "
                + "where m.perms = 'act:settle.delete' and r.deleted = false and r.role_key = 'admin'",
                Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from sys_role_menu rm "
                + "join sys_role r on r.id = rm.role_id join sys_menu m on m.id = rm.menu_id "
                + "where m.perms = 'act:settle.delete' and r.deleted = false and r.role_key <> 'admin'",
                Long.class)).isZero();
    }

    @Test
    @DisplayName("草稿与非草稿入口权限分离: 新接口拒绝草稿, 草稿删除走旧权限; 分叉批拒绝")
    void draftAndForkBoundaries() {
        String draft = "SA-DEL-D1";
        applyAt(draft, 0, null);
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of(draft))))).isEqualTo("STL-0002");
        String out = post("/api/settle/draft-delete", Map.of("ids", List.of(draft)));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_step", Long.class)).isZero();

        applyAt("SA-DEL-F1", 1, "BT-DEL-FORK");
        applyAt("SA-DEL-F2", 2, "BT-DEL-FORK");
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("SA-DEL-F1")))))
                .isEqualTo("STL-0002");
    }

    @Test
    @DisplayName("权限与范围: settle.apply 不能删非草稿; settle.delete 能删非草稿但不能删草稿; 越范围拒")
    void permissionsAndScope() {
        String pm = loginWithPoints("del_pm", "del_pm_role", "act:settle.apply", "act:project.tab.pm");
        String op = loginWithPoints("del_op", "del_op_role", "act:settle.delete", "act:project.tab.pm");
        String outsider = loginWithPoints("del_out", "del_out_role", "act:settle.delete", "act:project.tab.pm");
        long pmProject = insertProject(9102, "PRJ-DEL-PM", "删除权限项目", "del_pm", "del_pm");
        jdbc.update("update prj_project set pm = 'del_op', pms = '[\"del_op\"]'::jsonb where id = ?", projectId);
        String pmDraft = "SA-DEL-P1";
        String pmSubmitted = "SA-DEL-P2";
        String opDraft = "SA-DEL-O1";
        String opSubmitted = "SA-DEL-O2";
        applyAtPm(pmDraft, 0, pmProject, "del_pm", null);
        applyAtPm(pmSubmitted, 1, pmProject, "del_pm", null);
        applyAtPm(opDraft, 0, projectId, "del_op", null);
        applyAtPm(opSubmitted, 1, projectId, "del_op", null);

        assertThat(code(postAs(pm, "/api/settle/draft-delete", Map.of("ids", List.of(pmDraft))).getBody()))
                .isEqualTo("OK");
        assertThat(code(postAs(pm, "/api/settle/draft-delete", Map.of("ids", List.of(opDraft))).getBody()))
                .isEqualTo("STL-0001");
        assertThat(postAs(pm, "/api/settle/delete", Map.of("ids", List.of(pmSubmitted))).getStatusCode().value())
                .isEqualTo(403);
        assertThat(code(postAs(op, "/api/settle/delete", Map.of("ids", List.of(pmSubmitted))).getBody()))
                .isEqualTo("STL-0001");
        assertThat(code(postAs(op, "/api/settle/delete", Map.of("ids", List.of(opDraft))).getBody()))
                .isEqualTo("STL-0002");
        assertThat(code(postAs(op, "/api/settle/draft-delete", Map.of("ids", List.of(opDraft))).getBody()))
                .isEqualTo("AUTH-403");
        assertThat(code(postAs(op, "/api/settle/delete", Map.of("ids", List.of(opSubmitted))).getBody()))
                .isEqualTo("OK");
        assertThat(code(postAs(outsider, "/api/settle/delete", Map.of("ids", List.of(pmSubmitted))).getBody()))
                .isEqualTo("STL-0001");
    }

    @Test
    @DisplayName("并发双删同一单号: 仅一次 OK, 另一次 STL-0001 (禁 OK+updated:0)")
    void concurrentDoubleDeleteReturnsSingleOkAndNotFound() throws Exception {
        applyAt("SA-DEL-CONC", 1, null);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<String> task = () -> code(post("/api/settle/delete", Map.of("ids", List.of("SA-DEL-CONC"))));
            Future<String> f1 = pool.submit(task);
            Future<String> f2 = pool.submit(task);
            assertThat(List.of(f1.get(), f2.get())).containsExactlyInAnyOrder("OK", "STL-0001");
        } finally {
            pool.shutdownNow();
        }
    }

    private long applyAt(String code, int status, String batch) {
        return applyAtPm(code, status, projectId, SMOKE_NAME, batch);
    }

    private long applyAtPm(String code, int status, long pid, String pmName, String batch) {
        long id = nextApplyId++;
        insertApply(id, code, 9101, "删除测供应商甲", pid, "2026-11", status, 1,
                "镇江嘉创", 3, "100", pmUserId(pmName), pmName);
        if (batch != null) {
            jdbc.update("update settle_apply set batch_code = ? where id = ?", batch, id);
        }
        insertLine(id, "内容审核", "条", "100", "1", "100", "0");
        jdbc.update("insert into settle_apply_step (apply_id, version, node, action, operator_name) "
                + "values (?, 1, 'PM 提交', 1, ?)", id, pmName);
        Long lineId = jdbc.queryForObject("select max(id) from settle_apply_line where apply_id = ?",
                Long.class, id);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) "
                + "values ('settle_apply_line', ?, ?::jsonb)", lineId, OaJsonb.write(Map.of("stage", "标注")));
        return id;
    }

    private Long pmUserId(String name) {
        if (SMOKE_NAME.equals(name)) {
            return smokeUserId;
        }
        List<Long> ids = jdbc.queryForList("select id from sys_user where nickname = ? limit 1", Long.class, name);
        return ids.isEmpty() ? smokeUserId : ids.get(0);
    }

    private ResponseEntity<String> postAs(String session, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
    }

    private String loginWithPoints(String username, String roleKey, String... points) {
        ensureUser(username, username, PASSWORD);
        List<Long> rids = jdbc.queryForList("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long roleId;
        if (rids.isEmpty()) {
            roleId = jdbc.queryForObject("""
                    insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                    values (?, ?, 999, 5, 0, false) returning id
                    """, Long.class, roleKey + " 角色", roleKey);
        } else {
            roleId = rids.get(0);
        }
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.role', ?, jsonb_build_object('base', 'employee', 'points', ?::jsonb))
                on conflict (biz_object, biz_id) do update set data = excluded.data, deleted = false
                """, roleId, OaJsonb.write(points));
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return loginSession(username, PASSWORD);
    }
}
