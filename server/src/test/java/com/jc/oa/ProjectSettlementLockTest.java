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
 * 结算锁定所属客户 (ADR 0014 / ticket 03): 供应商结算首次正式提交才锁, 草稿/失败不锁;
 * 客户结算按明细与含税总额各自锁定, 仅设项目默认周期不锁; 锁定后不可换客户但可日常维护与更正.
 */
@Tag("data-safety")
class ProjectSettlementLockTest extends ProjectSettlementLockSupport {

    private static final String SUP_REASON = "已正式提交供应商结算申请";
    private static final String CUS_REASON = "已录入客户结算";

    @Test
    @DisplayName("供应商草稿不锁; 草稿提交/直接发起首次成功即锁; 退回/撤回/删除/结算完成均不解锁")
    void supplierDraftSubmitAndDirectSubmitLockForever() {
        assertDraftOnlyUnlocks();
        assertDraftSubmitLocksForever();
        assertWithdrawAndDraftDeleteStayLocked();
        assertDirectSubmitLocks();
    }

    private void assertDraftOnlyUnlocks() {
        String draftCode = createSettleProject("DRAFT");
        String draftResp = supplierCreate(draftCode, true);
        assertThat(read(draftResp, "$.code", String.class)).as(draftResp).isEqualTo("OK");
        assertThat(locked(draftCode)).isFalse();
        assertThat(lockReasons(draftCode)).isEmpty();
        String moved = post("/api/project/update",
                updateBase(draftCode, "PEB03-DRAFT-" + sfx, altCustomer));
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
    }

    private void assertDraftSubmitLocksForever() {
        String code = createSettleProject("DRAFT_SUBMIT");
        String created = supplierCreate(code, true);
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        String applyId = applyCodeOf(created);
        assertThat(locked(code)).isFalse();
        String submitted = post("/api/settle/draft-submit", Map.of("id", applyId));
        assertThat(read(submitted, "$.code", String.class)).as(submitted).isEqualTo("OK");
        assertLockedAndRejected(code, SUP_REASON, applyId);
        String rejected = post("/api/settle/reject", Map.of("id", applyId, "note", "退回测试"));
        assertThat(read(rejected, "$.code", String.class)).as(rejected).isEqualTo("OK");
        assertThat(locked(code)).isTrue();
        String resubmitted = post("/api/settle/resubmit", Map.of("id", applyId));
        assertThat(read(resubmitted, "$.code", String.class)).as(resubmitted).isEqualTo("OK");
        assertThat(read(post("/api/settle/reject", Map.of("id", applyId, "note", "再次退回")),
                "$.code", String.class)).isEqualTo("OK");
        String deleted = post("/api/settle/delete", Map.of("ids", List.of(applyId)));
        assertThat(read(deleted, "$.code", String.class)).as(deleted).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where code = ?",
                Integer.class, applyId)).isZero();
        assertThat(locked(code)).isTrue();
        assertThat(lockReasons(code)).containsExactly(SUP_REASON);
    }

    private void assertWithdrawAndDraftDeleteStayLocked() {
        String withdrawCode = createSettleProject("WITHDRAW");
        String wApply = applyCodeOf(post("/api/settle/create", settleCreateBody(withdrawCode, true)));
        assertThat(read(post("/api/settle/draft-submit", Map.of("id", wApply)), "$.code",
                String.class)).isEqualTo("OK");
        assertThat(read(post("/api/settle/withdraw", Map.of("id", wApply)), "$.code",
                String.class)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select status from settle_apply where code = ?",
                Integer.class, wApply)).isZero();
        assertThat(locked(withdrawCode)).as("退回草稿不解锁").isTrue();
        assertThat(read(post("/api/settle/draft-delete", Map.of("ids", List.of(wApply))), "$.code",
                String.class)).isEqualTo("OK");
        assertThat(locked(withdrawCode)).isTrue();
    }

    private void assertDirectSubmitLocks() {
        String directCode = createSettleProject("DIRECT");
        String direct = supplierCreate(directCode, false);
        assertThat(read(direct, "$.code", String.class)).as(direct).isEqualTo("OK");
        assertThat(locked(directCode)).isTrue();
        assertThat(lockReasons(directCode)).containsExactly(SUP_REASON);
        assertLockedAndRejected(directCode, SUP_REASON, applyCodeOf(direct));
    }

    @Test
    @DisplayName("供应商结算完成仍锁; 提交失败与中途失败不产生锁定")
    void supplierSettledStaysLockedAndFailedSubmitLeavesNoFact() {
        assertSettledStaysLocked();
        assertFailedSubmitLeavesNoFact();
    }

    private void assertSettledStaysLocked() {
        String settledCode = createSettleProject("SETTLED");
        String applyId = applyCodeOf(supplierCreate(settledCode, false));
        for (int i = 0; i < 4; i++) {
            String passed = post("/api/settle/pass", Map.of("id", applyId));
            assertThat(read(passed, "$.code", String.class)).as(passed).isEqualTo("OK");
        }
        assertThat(jdbc.queryForObject("select status from settle_apply where code = ?",
                Integer.class, applyId)).isEqualTo(5);
        assertThat(locked(settledCode)).isTrue();
        assertThat(lockReasons(settledCode)).containsExactly(SUP_REASON);
    }

    private void assertFailedSubmitLeavesNoFact() {
        String failCode = createSettleProject("FAIL");
        long failPid = pidOf(failCode);
        jdbc.update("update sys_user set status = 1 where username = ?", "s" + SUP_ID);
        String denied = supplierCreate(failCode, false);
        assertThat(read(denied, "$.code", String.class)).as(denied).isNotEqualTo("OK");
        assertThat(locked(failCode)).isFalse();
        assertThat(factCount(failCode, "supplier_settle_submit")).isZero();
        String draft = supplierCreate(failCode, true);
        assertThat(read(draft, "$.code", String.class)).as(draft).isEqualTo("OK");
        assertThat(read(post("/api/settle/draft-submit", Map.of("id", applyCodeOf(draft))),
                "$.code", String.class)).isNotEqualTo("OK");
        assertThat(locked(failCode)).isFalse();
        SettlePortalFixture.grantPortal(jdbc, passwordEncoder, SUP_ID, "锁定供应商9598");
        assertWriteFailureRollsBack(failCode, failPid);
        assertThat(locked(failCode)).as("写入中途失败回滚不产生锁定").isFalse();
        assertThat(factCount(failCode, "supplier_settle_submit")).isZero();
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where project_id = ?",
                Integer.class, failPid)).isEqualTo(1);
        assertThat(read(supplierCreate(failCode, false), "$.code", String.class)).isEqualTo("OK");
        assertThat(locked(failCode)).isTrue();
    }

    private void assertWriteFailureRollsBack(String failCode, long failPid) {
        jdbc.execute("drop trigger if exists psl_fail_trg on settle_apply");
        jdbc.execute("drop function if exists psl_fail_fn()");
        jdbc.execute("create function psl_fail_fn() returns trigger language plpgsql as $$ "
                + "begin raise exception 'boom'; end $$");
        jdbc.execute("create trigger psl_fail_trg before insert on settle_apply for each row when "
                + "(new.project_id = " + failPid + ") execute function psl_fail_fn()");
        try {
            ResponseEntity<String> resp = rest.exchange("/api/settle/create", HttpMethod.POST,
                    new HttpEntity<>(settleCreateBody(failCode, false), cookieHeader(cookie)),
                    String.class);
            assertThat(String.valueOf(resp.getBody())).doesNotContain("\"code\":\"OK\"");
        } finally {
            jdbc.execute("drop trigger if exists psl_fail_trg on settle_apply");
            jdbc.execute("drop function if exists psl_fail_fn()");
        }
    }

    @Test
    @DisplayName("客户结算明细/含税总额各自独立锁, 仅周期配置不锁; 原客户不变可维护/更正")
    void customerSettlementDetailGrossAndCycle() {
        assertOnlyCycleDoesNotLock();
        assertDetailLocksAndKeepsMaintenance();
        assertGrossLocksAndCorrectionAllowed();
    }

    private void assertOnlyCycleDoesNotLock() {
        String cycleCode = createSettleProject("CYCLE");
        String cycle = saveProjectCycle(cycleCode, "monthly");
        assertThat(read(cycle, "$.code", String.class)).as(cycle).isEqualTo("OK");
        assertThat(locked(cycleCode)).as("仅设项目默认周期不锁").isFalse();
        assertThat(lockReasons(cycleCode)).isEmpty();
        assertThat(read(post("/api/project/update",
                updateBase(cycleCode, "PEB03-CYCLE-" + sfx, altCustomer)), "$.code", String.class))
                .isEqualTo("OK");
    }

    private void assertDetailLocksAndKeepsMaintenance() {
        String detailCode = createSettleProject("DETAIL");
        String detail = customerSaveDetail(detailCode, "2026-11", "2026-11-01", "2026-11-30", 3);
        assertThat(read(detail, "$.code", String.class)).as(detail).isEqualTo("OK");
        assertThat(locked(detailCode)).isTrue();
        assertThat(lockReasons(detailCode)).containsExactly(CUS_REASON);
        assertLockedAndRejected(detailCode, CUS_REASON, "30.00");
        Map<String, Object> sameCustomer = updateBase(detailCode, "PEB03-改名-" + sfx, pool);
        sameCustomer.put("accuracy", 95);
        String kept = post("/api/project/update", sameCustomer);
        assertThat(read(kept, "$.code", String.class)).as(kept).isEqualTo("OK");
        assertThat(rowOf(detailCode)).containsEntry("name", "PEB03-改名-" + sfx)
                .containsEntry("customer", pool);
    }

    private void assertGrossLocksAndCorrectionAllowed() {
        String grossCode = createSettleProject("GROSS");
        String invalid = customerSaveGross(grossCode, "2026-11", "2026-11-01", "2026-11-30", "-1");
        assertThat(read(invalid, "$.code", String.class)).as(invalid).isNotEqualTo("OK");
        assertThat(locked(grossCode)).as("写入失败不产生锁定").isFalse();
        assertThat(factCount(grossCode, "customer_settle")).isZero();
        String gross = customerSaveGross(grossCode, "2026-11", "2026-11-01", "2026-11-30", "50000");
        assertThat(read(gross, "$.code", String.class)).as(gross).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line l "
                + "join settle_customer c on c.id = l.customer_id where c.project_id = ? "
                + "and l.deleted = false", Integer.class, pidOf(grossCode))).isZero();
        assertThat(locked(grossCode)).as("无客户结算明细也能判断").isTrue();
        assertThat(lockReasons(grossCode)).containsExactly(CUS_REASON);
        assertLockedAndRejected(grossCode, CUS_REASON, "50000");
        Long recordId = jdbc.queryForObject("select id from settle_customer where project_id = ? "
                + "and deleted = false", Long.class, pidOf(grossCode));
        Map<String, Object> correction = customerSaveBody(grossCode, "2026-11",
                "2026-11-01", "2026-11-30", "gross", "40000");
        correction.put("recordId", recordId);
        correction.put("version", 1);
        correction.put("reason", "客户复核调整");
        String corrected = post("/api/settle/customer-save", correction);
        assertThat(read(corrected, "$.code", String.class)).as(corrected).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer where id = ?",
                String.class, recordId)).isEqualTo("40000.00");
        assertThat(jdbc.queryForObject("select snapshot_customer_id from settle_customer where id = ?",
                Long.class, recordId)).isEqualTo(Long.valueOf(pool));
        assertThat(locked(grossCode)).isTrue();
    }

    @Test
    @DisplayName("无权查看结算的角色只见锁定与新建指引, 不泄露结算原因/金额/单据")
    void settlementLockReasonRespectsReadPermission() {
        String code = createSettleProject("PERM");
        String created = supplierCreate(code, false);
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        String applyId = applyCodeOf(created);
        String noSettle = noSettleSession();
        ResponseEntity<String> resp = rest.exchange("/api/project/" + code, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(noSettle)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        Map<String, Object> row = projectRowOfAs(noSettle, code);
        assertThat(row).containsEntry("customerLocked", true);
        assertThat((List<?>) row.get("customerLockReasons")).isEmpty();
        assertThat(String.valueOf(row.get("customerChangeGuide"))).contains("新建项目");
        assertThat(body).doesNotContain(SUP_REASON).doesNotContain(applyId);
        assertThat(lockReasons(code)).containsExactly(SUP_REASON);
    }

    private String noSettleSession() {
        String username = "pcl_settle_nosettle";
        String roleKey = "pcl_settle_nosettle_rl";
        Long uid = ensureUser(username, "无结算权限用户", "PclNoSettle123");
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values ('结算锁定无点角色', ?, 995, 1, 0, false)", roleKey);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "'{\"base\":\"business\",\"points\":[\"act:project.tab.all\"]}'::jsonb from sys_role r where r.role_key = ?",
                roleKey);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return loginSession(username, "PclNoSettle123");
    }

    private Map<String, Object> projectRowOfAs(String session, String code) {
        ResponseEntity<String> resp = rest.exchange("/api/project/" + code, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        List<Map<String, Object>> rows = read(resp.getBody(), "$.data.rows", List.class);
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    private void assertLockedAndRejected(String code, String reason, String sensitive) {
        assertThat(locked(code)).isTrue();
        assertThat(lockReasons(code)).containsExactly(reason);
        String blocked = post("/api/project/update", updateBase(code, "PEB03-BLOCK-" + sfx, altCustomer));
        assertThat(read(blocked, "$.code", String.class)).isEqualTo("PRJ-0079");
        String message = read(blocked, "$.message", String.class);
        assertThat(message).contains(reason).contains("新建项目");
        if (sensitive != null) {
            assertThat(message).doesNotContain(sensitive).doesNotContain(SUP_NAME)
                    .doesNotContain("语音转写");
        }
        assertThat(jdbc.queryForObject("select customer_id from prj_project where code = ?",
                Long.class, code)).isEqualTo(Long.valueOf(pool));
    }
}
