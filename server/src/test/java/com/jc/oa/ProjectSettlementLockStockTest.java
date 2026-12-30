package com.jc.oa;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算锁定存量核对 (ticket 03): 当前结算记录 + 可追溯历史 (申请/流转步骤/项目留痕/统一留痕/计价台账)
 * 判锁; 单凭草稿创建记录不锁; 早期提交-撤回-删草稿无留痕的范围如实记证据缺口, 不造事实.
 */
@Tag("data-safety")
class ProjectSettlementLockStockTest extends ProjectSettlementLockSupport {

    private static final String SUP_REASON = "已正式提交供应商结算申请";
    private static final String CUS_REASON = "已录入客户结算";

    @Test
    @DisplayName("无事实行的存量项目按当前结算与可追溯历史判锁, 草稿创建记录不锁")
    void stockSettlementLockEvidence() {
        assertSupplierStockEvidence();
        assertDraftOnlyAndCustomerStockEvidence();
    }

    private void assertSupplierStockEvidence() {
        String directLog = stockProject("SL1");
        insertLog(pidOf(directLog), "发起结算申请", null, null, null, "发起结算申请详情", "2026-12-01 10:00:00");
        assertLocked(directLog, SUP_REASON);

        String trail = stockProject("SL2");
        insertTrail(trail, "STATUS_CHANGE", "settle_apply", "SUBMIT");
        assertLocked(trail, SUP_REASON);

        String history = stockProject("SL3");
        insertHistory(pidOf(history), "execution", "execution_settlement",
                "{\"event\":\"DRAFT_SUBMIT\"}", "psl-hist-" + sfx + "-SL3");
        assertLocked(history, SUP_REASON);

        String apply = stockProject("SL4");
        long applyId = insertApplyRow(apply, "PSL-SA-SUB-" + sfx);
        insertStep(applyId, 1);
        assertLocked(apply, SUP_REASON);
    }

    private void assertDraftOnlyAndCustomerStockEvidence() {
        String draftOnly = stockProject("SL5");
        long draftId = insertApplyRow(draftOnly, "PSL-SA-DRAFT-" + sfx);
        insertStep(draftId, 0);
        insertTrail(draftOnly, "STATUS_CHANGE", "settle_apply", "CREATE");
        insertHistory(pidOf(draftOnly), "execution", "execution_settlement",
                "{\"event\":\"CREATE\"}", "psl-hist-" + sfx + "-SL5");
        insertLog(pidOf(draftOnly), "存结算草稿", null, null, null, "草稿详情", "2026-12-28 10:00:00");
        assertThat(locked(draftOnly)).as("单凭草稿创建记录不锁").isFalse();
        assertThat(lockReasons(draftOnly)).isEmpty();

        String customerRow = stockProject("SC1");
        insertCustomerRow(pidOf(customerRow), "2026-11", "gross", true);
        assertLocked(customerRow, CUS_REASON);

        String customerHistory = stockProject("SC2");
        insertHistory(pidOf(customerHistory), "customer", "customer_settlement_gross",
                "{\"settlementMode\":\"gross\"}", "psl-hist-" + sfx + "-SC2");
        assertLocked(customerHistory, CUS_REASON);

        String customerTrail = stockProject("SC3");
        insertTrail(customerTrail, "FIELD_CHANGE", "customer_settlement", "CREATE");
        assertLocked(customerTrail, CUS_REASON);
    }

    @Test
    @DisplayName("迁移重放: 回填结算存量事实, 草案不造事实, 无法还原的早期提交缺口如实记录")
    void migrationBackfillsSettlementFactsAndGap() throws Exception {
        String submitted = stockProject("MR1");
        long submittedId = insertApplyRow(submitted, "PSL-SA-MR1-" + sfx);
        jdbc.update("update settle_apply set status = 1 where id = ?", submittedId);
        String withdrawn = stockProject("MR2");
        long withdrawnId = insertApplyRow(withdrawn, "PSL-SA-MR2-" + sfx);
        insertStep(withdrawnId, 1);
        insertStep(withdrawnId, 4);
        String draft = stockProject("MR3");
        long draftId = insertApplyRow(draft, "PSL-SA-MR3-" + sfx);
        insertStep(draftId, 0);
        String logSubmit = stockProject("MR4");
        insertLog(pidOf(logSubmit), "发起结算申请", null, null, null, "存量提交", "2026-12-01 10:00:00");
        String trailSubmit = stockProject("MR5");
        insertTrail(trailSubmit, "STATUS_CHANGE", "settle_apply", "SUBMIT");
        String histSubmit = stockProject("MR6");
        insertHistory(pidOf(histSubmit), "execution", "execution_settlement",
                "{\"event\":\"SUBMIT\"}", "psl-hist-" + sfx + "-MR6");

        reseedFrom("db/migration/V445__project_customer_lock_settlement.sql");
        assertSupplierBackfill(submitted, withdrawn, draft, logSubmit, trailSubmit, histSubmit);
        reseedFrom("db/migration/V445__project_customer_lock_settlement.sql");
        assertThat(factCount(submitted, "supplier_settle_submit")).isEqualTo(1);
    }

    @Test
    @DisplayName("迁移重放: 回填客户结算存量 (含无明细总额/软删) 并记录留痕前已删草稿缺口")
    void migrationBackfillsCustomerFactsAndGap() throws Exception {
        String gross = stockProject("MC1");
        insertCustomerRow(pidOf(gross), "2026-11", "gross", false);
        String deletedCustomer = stockProject("MC2");
        insertCustomerRow(pidOf(deletedCustomer), "2026-11", "detail", true);
        String histCustomer = stockProject("MC3");
        insertHistory(pidOf(histCustomer), "customer", "customer_settlement",
                "{\"settlementMode\":\"detail\"}", "psl-hist-" + sfx + "-MC3");
        String trailCustomer = stockProject("MC4");
        insertTrail(trailCustomer, "FIELD_CHANGE", "customer_settlement", "CREATE");
        String gapProject = stockProject("MG1");
        insertLog(pidOf(gapProject), "存结算草稿", null, null, null, "旧草稿", "2026-12-01 10:00:00");
        String liveDraft = stockProject("MG2");
        insertLog(pidOf(liveDraft), "存结算草稿", null, null, null, "在库草稿", "2026-12-01 10:00:00");
        insertApplyRow(liveDraft, "PSL-SA-MG2-" + sfx);

        reseedFrom("db/migration/V445__project_customer_lock_settlement.sql");
        assertCustomerBackfill(gross, deletedCustomer, histCustomer, trailCustomer);
        assertGapBackfill(gapProject, liveDraft);
        reseedFrom("db/migration/V445__project_customer_lock_settlement.sql");
        assertThat(gapCount(gapProject, "supplier_settle_pre_trail")).isEqualTo(1);
    }

    private void assertSupplierBackfill(String submitted, String withdrawn, String draft,
            String logSubmit, String trailSubmit, String histSubmit) {
        assertThat(factCount(submitted, "supplier_settle_submit")).isEqualTo(1);
        assertThat(factCount(withdrawn, "supplier_settle_submit")).isEqualTo(1);
        assertThat(factCount(draft, "supplier_settle_submit")).isZero();
        assertThat(factCount(logSubmit, "supplier_settle_submit")).isEqualTo(1);
        assertThat(factCount(trailSubmit, "supplier_settle_submit")).isEqualTo(1);
        assertThat(factCount(histSubmit, "supplier_settle_submit")).isEqualTo(1);
        assertThat(locked(submitted)).isTrue();
        assertThat(lockReasons(submitted)).containsExactly(SUP_REASON);
    }

    private void assertCustomerBackfill(String gross, String deletedCustomer, String histCustomer,
            String trailCustomer) {
        assertThat(factCount(gross, "customer_settle")).isEqualTo(1);
        assertThat(factCount(deletedCustomer, "customer_settle")).isEqualTo(1);
        assertThat(factCount(histCustomer, "customer_settle")).isEqualTo(1);
        assertThat(factCount(trailCustomer, "customer_settle")).isEqualTo(1);
    }

    private void assertGapBackfill(String gapProject, String liveDraft) {
        assertThat(factCount(gapProject, "supplier_settle_submit")).isZero();
        assertThat(gapCount(gapProject, "supplier_settle_pre_trail")).isEqualTo(1);
        assertThat(factCount(liveDraft, "supplier_settle_submit")).isZero();
        assertThat(gapCount(liveDraft, "supplier_settle_pre_trail")).isZero();
        assertThat(locked(gapProject)).as("缺口不造锁定").isFalse();
        assertThat(locked(liveDraft)).as("在库草稿不锁").isFalse();
    }

    private String stockProject(String tag) {
        String code = "PEB03-" + tag + "-" + sfx;
        insertProject(code, "PEB03-存量" + tag + "-" + sfx, 1, null);
        return code;
    }

    private void assertLocked(String code, String reason) {
        assertThat(locked(code)).as(code + " locked").isTrue();
        assertThat(lockReasons(code)).containsExactly(reason);
    }

    private long insertApplyRow(String code, String applyCode) {
        return jdbc.queryForObject("""
                insert into settle_apply (code, project_id, project_name, supplier_id, supplier_name,
                    period, pay_month, payer_id, payer_name, status, version, amount_total, initiator_name)
                values (?, ?, ?, ?, ?, '2026-11', '2026-12', 1, ?, 0, 1, 200, '存量')
                returning id
                """, Long.class, applyCode, pidOf(code), "PEB03-申请" + applyCode, SUP_ID, SUP_NAME, PAYER);
    }

    private void insertStep(long applyId, int action) {
        jdbc.update("insert into settle_apply_step (apply_id, version, node, action, operator_name) "
                + "values (?, 1, 'PM 提交', ?, '存量')", applyId, action);
    }

    private void insertTrail(String code, String kind, String docType, String action) {
        jdbc.update("""
                insert into biz_trail_record (kind, doc_type, doc_code, project_code, action, source)
                values (?, ?, 'PSL-DOC', ?, ?, 'USER')
                """, kind, docType, code, action);
    }

    private void insertHistory(long pid, String side, String entryKind, String snapshot, String dedup) {
        jdbc.update("""
                insert into pricing_history (side, entry_kind, project_id, snapshot, dedup_key)
                values (?, ?, ?, ?::jsonb, ?)
                """, side, entryKind, pid, snapshot, dedup);
    }

    private void insertCustomerRow(long pid, String period, String mode, boolean deleted) {
        jdbc.update("""
                insert into settle_customer (project_id, period, amount_total, settlement_mode, deleted)
                values (?, ?, 0, ?, ?)
                """, pid, period, mode, deleted);
    }
}
