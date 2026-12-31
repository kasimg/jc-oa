package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 财务锁定后的日常维护、拒绝回滚与失败写入 (ticket 04):
 * 同客户可继续维护/补开票/收款, 新项目不带旧单据; 被拒不改变人员与单据归属;
 * 失败的业务写入不留下错误锁定.
 */
@Tag("data-safety")
class ProjectCustomerLockFinanceFlowTest extends ProjectCustomerLockFinanceSupport {

    @Test
    @DisplayName("同客户日常维护与继续业务可用; 新项目不带走旧费用/资金记录")
    void sameCustomerMaintenanceAndContinuationWork() {
        String name = "日常维护项目" + sfx;
        String code = createSimpleProject(name);
        long poolId = Long.parseLong(pool);
        long contactA = insertContact(poolId, "维护对接甲" + sfx);
        long contactB = insertContact(poolId, "维护对接乙" + sfx);
        Map<String, Object> withContact = updateBase(code, name, pool);
        withContact.put("customerContacts", List.of(String.valueOf(contactA)));
        assertThat(read(post("/api/project/update", withContact), "$.code", String.class)).isEqualTo("OK");

        applyProjectReim(code, name, "120");
        assertThat(locked(code)).isTrue();
        Map<String, Object> maintain = updateBase(code, "日常维护改名" + sfx, pool);
        maintain.put("customerContacts", List.of(String.valueOf(contactB)));
        maintain.put("pms", List.of("沈枭雄", "赵一凡"));
        maintain.put("bizOwners", List.of("周颖"));
        maintain.put("deadline", "2026-12-31");
        maintain.put("accuracy", 95);
        maintain.put("tags", List.of("加急"));
        String saved = post("/api/project/update", maintain);
        assertThat(read(saved, "$.code", String.class)).as(saved).isEqualTo("OK");
        Map<String, Object> row = rowOf(code);
        assertThat(row).containsEntry("name", "日常维护改名" + sfx)
                .containsEntry("customer", pool).containsEntry("deadline", "2026-12-31")
                .containsEntry("accuracy", 95).containsEntry("bizOwners", List.of("周颖"));
        assertThat((List<?>) row.get("customerContacts")).hasSize(1);
        assertThat(lockReasons(code)).contains("已发生项目报销");

        String ar = manualReceivable(code, "80");
        confirmReceipt(ar, "2026-12-18");
        launchInvoice(code, "INV-MAINT-" + sfx, "106.00");
        assertThat(lockReasons(code)).contains("已发生项目报销", "已发生应收", "已发生客户回款", "已发生开票");

        assertNewProjectIsolated(code, "新客户项目" + sfx);
    }

    private void assertNewProjectIsolated(String oldCode, String newName) {
        String newCode = createSimpleProject(newName);
        String movedNew = post("/api/project/update", updateBase(newCode, newName, altCustomer));
        assertThat(read(movedNew, "$.code", String.class)).as(movedNew).isEqualTo("OK");
        assertThat(locked(newCode)).isFalse();
        assertThat(lockReasons(newCode)).isEmpty();
        long newPid = pidOf(newCode);
        assertThat(countByProject("reim_reimbursement", newPid)).isZero();
        assertThat(countByProject("fin_expense", newPid)).isZero();
        assertThat(countByProject("fin_invoice", newPid)).isZero();
        assertThat(countByProject("fin_receivable", newPid)).isZero();
        assertThat(countByProject("fin_receivable_receipt", newPid)).isZero();
        assertThat(countByProject("reim_reimbursement", pidOf(oldCode))).isEqualTo(1);
    }

    @Test
    @DisplayName("换客户被拒不改变项目、人员、历史单据及归属")
    void rejectedChangeKeepsProjectPeopleAndDocuments() {
        String name = "拒绝保留项目" + sfx;
        String code = createSimpleProject(name);
        long pid = pidOf(code);
        long poolId = Long.parseLong(pool);
        long contact = insertContact(poolId, "保留对接人" + sfx);
        Map<String, Object> init = updateBase(code, name, pool);
        init.put("customerContacts", List.of(String.valueOf(contact)));
        assertThat(read(post("/api/project/update", init), "$.code", String.class)).isEqualTo("OK");

        String arCode = manualReceivable(code, "90");
        confirmReceipt(arCode, "2026-12-19");
        launchInvoice(code, "INV-KEEP-" + sfx, "106.00");
        Map<String, Object> before = rowOf(code);
        int logsBefore = logCount(code);
        int invoiceCount = jdbc.queryForObject("select count(*) from fin_invoice where project_id = ?",
                Integer.class, pid);
        String blocked = post("/api/project/update", updateBase(code, "越权换客户" + sfx, altCustomer));
        assertThat(read(blocked, "$.code", String.class)).as(blocked).isEqualTo("PRJ-0079");
        assertThat(read(blocked, "$.message", String.class)).contains("新建项目");

        Map<String, Object> after = rowOf(code);
        assertThat(after).containsEntry("name", name).containsEntry("customer", pool)
                .containsEntry("pm", before.get("pm"))
                .containsEntry("bizOwners", before.get("bizOwners"));
        assertThat((List<?>) after.get("customerContacts")).hasSize(1);
        assertThat(logCount(code)).isEqualTo(logsBefore);
        assertThat(jdbc.queryForObject("select count(*) from fin_invoice where project_id = ?",
                Integer.class, pid)).isEqualTo(invoiceCount);
        assertThat(jdbc.queryForObject("select customer_id from fin_receivable where code = ?",
                Long.class, arCode)).isEqualTo(poolId);
        assertThat(jdbc.queryForObject("select project_id from fin_receivable where code = ?",
                Long.class, arCode)).isEqualTo(pid);
        assertThat(jdbc.queryForObject("select project_id from fin_invoice where invoice_no = ?",
                Long.class, "INV-KEEP-" + sfx)).isEqualTo(pid);
    }

    @Test
    @DisplayName("旧页面与直接请求: 提交前出现新资金事后换客户被拒, 失败业务写入不锁")
    void stalePageRejectedAndFailedBusinessWriteLeavesNoLock() {
        String name = "旧页面项目" + sfx;
        String code = createSimpleProject(name);
        Map<String, Object> staleBody = updateBase(code, name, altCustomer);
        saveProjectExpense(code, "100");
        String stale = post("/api/project/update", staleBody);
        assertThat(read(stale, "$.code", String.class)).as(stale).isEqualTo("PRJ-0079");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where code = ?",
                Long.class, code)).isEqualTo(Long.valueOf(pool));

        String failExpName = "失败费用项目" + sfx;
        String failExpCode = createSimpleProject(failExpName);
        String badExpense = post("/api/expense/save", Map.of("kind", "project", "project", failExpCode,
                "attributionMonth", "2026-12", "occurredOn", "2026-12-10", "amount", "100",
                "reim", "NO-SUCH-REIM-" + sfx));
        assertThat(read(badExpense, "$.code", String.class)).as(badExpense).isNotEqualTo("OK");
        assertThat(locked(failExpCode)).isFalse();
        assertThat(factCount(failExpCode)).isZero();
        assertThat(countByProject("fin_expense", pidOf(failExpCode))).isZero();

        String failInvName = "失败开票项目" + sfx;
        String failInvCode = createSimpleProject(failInvName);
        String badInvoice = post("/api/ar/invoice-launch", Map.of("customer", pool, "proj", failInvCode,
                "invoiceNo", "INV-BAD-" + sfx, "issuedOn", "2026-12-01", "type", "专票", "tax", "6%",
                "deduct", "全额抵扣", "amount", "0"));
        assertThat(read(badInvoice, "$.code", String.class)).as(badInvoice).isEqualTo("AR-0005");
        assertThat(locked(failInvCode)).isFalse();
        assertThat(factCount(failInvCode)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from fin_invoice where project_id = ?",
                Integer.class, pidOf(failInvCode))).isZero();
    }

    @Test
    @DisplayName("换客户成功后旧页面财务请求不能用旧客户挂新客户项目")
    void staleFinanceFormAfterCustomerMoveRejected() {
        String name = "转客户财务表单" + sfx;
        String code = createSimpleProject(name);
        String moved = post("/api/project/update", updateBase(code, name, altCustomer));
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
        long pid = pidOf(code);
        String stale = post("/api/ar/manual-entry", Map.of("customer", pool, "proj", code,
                "amount", "50", "remark", "旧页面应收"));
        assertThat(read(stale, "$.code", String.class)).as(stale).isEqualTo("AR-0005");
        assertThat(locked(code)).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from fin_receivable where project_id = ?",
                Integer.class, pid)).isZero();
        String fresh = post("/api/ar/manual-entry", Map.of("customer", altCustomer, "proj", code,
                "amount", "50", "remark", "新客户应收"));
        assertThat(read(fresh, "$.code", String.class)).as(fresh).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select customer_id from fin_receivable where project_id = ?",
                Long.class, pid)).isEqualTo(Long.valueOf(altCustomer));
        assertThat(lockReasons(code)).containsExactly("已发生应收");
    }


    @Test
    @DisplayName("财务锁定原因按域权限过滤: 无财务权限角色只见锁定与指引, 有权限角色见全部财务原因")
    void financeLockReasonsRespectDomainReadPermission() {
        String name = "财务权限锁定项目" + sfx;
        String code = createSimpleProject(name);
        saveProjectExpense(code, "100");
        String ar = manualReceivable(code, "120");
        confirmReceipt(ar, "2026-12-20");
        launchInvoice(code, "INV-PERM-" + sfx, "106.00");
        applyProjectReim(code, name, "80");
        List<String> all = List.of("已发生项目报销", "已发生项目专项费用", "已发生开票", "已发生应收", "已发生客户回款");

        String hiddenSession = financeRoleSession("pcl_fin_hidden_" + sfx, "pcl_fin_hidden_rl_" + sfx,
                "无财务权限", "[\"act:project.tab.all\"]");
        ResponseEntity<String> hiddenResp = rest.exchange("/api/project/" + code,
                HttpMethod.GET, new HttpEntity<>(cookieHeader(hiddenSession)), String.class);
        assertThat(hiddenResp.getStatusCode().value()).isEqualTo(200);
        Map<String, Object> hiddenRow = projectRowOfAs(hiddenSession, code);
        assertThat(hiddenRow).containsEntry("customerLocked", true);
        assertThat((List<?>) hiddenRow.get("customerLockReasons")).isEmpty();
        assertThat(String.valueOf(hiddenRow.get("customerChangeGuide"))).contains("新建项目");
        for (String reason : all) {
            assertThat(hiddenResp.getBody()).doesNotContain(reason);
        }

        String visibleSession = financeRoleSession("pcl_fin_visible_" + sfx, "pcl_fin_visible_rl_" + sfx,
                "有财务权限", "[\"act:project.tab.all\",\"act:reim.pay\",\"act:cost.edit\",\"act:ar.invoice\",\"act:ar.receipt\",\"act:dunning\"]");
        Map<String, Object> visibleRow = projectRowOfAs(visibleSession, code);
        assertThat(visibleRow).containsEntry("customerLocked", true);
        @SuppressWarnings("unchecked")
        List<String> visibleReasons = (List<String>) visibleRow.get("customerLockReasons");
        assertThat(visibleReasons).containsExactlyElementsOf(all);
    }

    private String financeRoleSession(String username, String roleKey, String nickname, String pointsJson) {
        Long uid = ensureUser(username, nickname, "PclFinPerm123");
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 993, 1, 0, false)", "财务锁定权限角色-" + roleKey, roleKey);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                "{\"base\":\"business\",\"points\":" + pointsJson + "}", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ? on conflict (user_id, role_id) do nothing", uid, roleKey);
        return loginSession(username, "PclFinPerm123");
    }

    private Map<String, Object> projectRowOfAs(String session, String code) {
        ResponseEntity<String> resp = rest.exchange("/api/project/" + code, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = read(resp.getBody(), "$.data.rows", List.class);
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    private int factCount(String code) {
        return jdbc.queryForObject("select count(*) from prj_customer_lock f join prj_project p on p.id = f.project_id "
                + "where p.code = ?", Integer.class, code);
    }

    private int countByProject(String table, long projectId) {
        return jdbc.queryForObject("select count(*) from " + table + " where project_id = ?",
                Integer.class, projectId);
    }
}
