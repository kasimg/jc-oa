package com.jc.oa;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 存量财务事实核对 (ticket 04): 当前记录/已删记录/费用归属历史/业务时间线与历史已回款应收
 * 均可判锁; 迁移幂等回填事实, 不补造业务事实.
 */
@Tag("data-safety")
class ProjectCustomerLockFinanceStockTest extends ProjectCustomerLockFinanceSupport {

    @Test
    @DisplayName("存量项目报销/专项费用/开票/应收/回款按当前与历史证据分别判锁")
    void stockFinanceRowsAndHistoryLockIndependently() {
        long cust = Long.parseLong(pool);
        assertReimStock(cust);
        assertExpenseStock(cust);
        assertInvoiceStock(cust);
        assertReceivableStock(cust);
        assertReceiptStock(cust);
    }

    private void assertReimStock(long cust) {
        String name = "存量报销项目" + sfx;
        String code = insertProject("PCLSF-REIM-" + sfx, name, 1, cust);
        jdbc.update("insert into reim_reimbursement (code, user_id, person_name, amount, reason, "
                + "fee_type, project_id, state) values (?, ?, '存量', 100, '存量报销', 1, ?, 2)",
                "BXMS" + shortSfx(), smokeUserId, pidOf(code));
        assertThat(lockReasons(code)).containsExactly("已发生项目报销");
        assertChangeBlocked(code, name, "已发生项目报销");
    }

    private void assertExpenseStock(long cust) {
        String name = "存量专项项目" + sfx;
        String code = insertProject("PCLSF-EXP-" + sfx, name, 1, cust);
        jdbc.update("insert into fin_expense (code, kind, project_id, project_code, attribution_month, "
                + "amount, deleted) values (?, 'project', ?, ?, '2026-12', 0, true)",
                "FYS" + shortSfx(), pidOf(code), code);
        assertThat(lockReasons(code)).containsExactly("已发生项目专项费用");
        assertChangeBlocked(code, name, "已发生项目专项费用");

        String histName = "存量归属历史项目" + sfx;
        String histCode = insertProject("PCLSF-HIST-" + sfx, histName, 1, cust);
        long expenseId = jdbc.queryForObject("insert into fin_expense (code, kind, attribution_month, amount) "
                + "values (?, 'public', '2026-12', 0) returning id", Long.class, "FYP" + shortSfx());
        jdbc.update("insert into fin_expense_log (expense_id, action, before_json, after_json) "
                + "values (?, 'ATTRIBUTE', ?::jsonb, ?::jsonb)", expenseId,
                "{\"kind\":\"project\",\"project\":\"" + histCode + "\"}",
                "{\"kind\":\"public\",\"project\":\"\"}");
        assertThat(lockReasons(histCode)).containsExactly("已发生项目专项费用");
    }

    private void assertInvoiceStock(long cust) {
        String name = "存量开票项目" + sfx;
        String code = insertProject("PCLSF-INV-" + sfx, name, 1, cust);
        jdbc.update("insert into fin_invoice (invoice_no, direction, invoice_type, issued_on, amount_incl, "
                + "tax_rate, deduct_type, pay_state, customer_id, project_id, amount_excl, tax_amount, deleted) "
                + "values (?, 1, '专票', DATE '2026-12-01', 106, 0.06, 1, 0, ?, ?, 100, 6, true)",
                "STK-INV-" + sfx, cust, pidOf(code));
        assertThat(lockReasons(code)).containsExactly("已发生开票");
        assertChangeBlocked(code, name, "已发生开票");
    }

    private void assertReceivableStock(long cust) {
        String name = "存量应收项目" + sfx;
        String code = insertProject("PCLSF-AR-" + sfx, name, 1, cust);
        jdbc.update("insert into fin_receivable (code, customer_id, customer_name, project_id, amount, status) "
                + "values (?, ?, '夹具客户', ?, 100, 1)", "AR-S-" + sfx, cust, pidOf(code));
        assertThat(lockReasons(code)).containsExactly("已发生应收");
        assertChangeBlocked(code, name, "已发生应收");
    }

    private void assertReceiptStock(long cust) {
        String name = "存量回款项目" + sfx;
        String code = insertProject("PCLSF-RCPT-" + sfx, name, 1, cust);
        long pid = pidOf(code);
        long arId = jdbc.queryForObject("insert into fin_receivable (code, customer_id, customer_name, project_id, "
                + "amount, status) values (?, ?, '夹具客户', ?, 100, 1) returning id", Long.class,
                "AR-R-" + sfx, cust, pid);
        jdbc.update("insert into fin_receivable_receipt (receivable_id, receivable_code, customer_id, project_id, "
                + "amount, received_on, source, operator_name) values (?, ?, ?, ?, 100, DATE '2026-12-15', "
                + "'SINGLE', '存量')", arId, "AR-R-" + sfx, cust, pid);
        assertThat(lockReasons(code)).contains("已发生应收", "已发生客户回款");
        assertChangeBlocked(code, name, "已发生客户回款");

        String legacyCode = insertProject("PCLSF-LEG-" + sfx, "存量历史回款项目" + sfx, 1, cust);
        jdbc.update("insert into fin_receivable (code, customer_id, customer_name, project_id, amount, status, "
                + "received_on) values (?, ?, '夹具客户', ?, 100, 2, DATE '2026-12-16')",
                "AR-L-" + sfx, cust, pidOf(legacyCode));
        assertThat(lockReasons(legacyCode)).contains("已发生客户回款");
    }

    @Test
    @DisplayName("业务时间线可追回开票/应收历史与改挂前项目")
    void trailEvidenceRecoversHistoricalProjects() {
        long cust = Long.parseLong(pool);
        String trailCode = insertProject("PCLSF-TR-" + sfx, "存量时间线项目" + sfx, 1, cust);
        jdbc.update("insert into biz_trail_record (kind, doc_type, doc_code, project_code, project_codes, "
                + "source, action, payload) values ('STATUS_CHANGE', 'sales_invoice', ?, ?, '[]'::jsonb, "
                + "'USER', 'CREATE', '{}'::jsonb)", "TR-" + sfx, trailCode);
        assertThat(lockReasons(trailCode)).containsExactly("已发生开票");

        String oldCode = insertProject("PCLSF-OLD-" + sfx, "存量改挂前项目" + sfx, 1, cust);
        String newCode = insertProject("PCLSF-NEW-" + sfx, "存量改挂后项目" + sfx, 1, cust);
        insertTrailProjectChange(oldCode, newCode);
        assertThat(lockReasons(oldCode)).containsExactly("已发生应收");
    }

    private void insertTrailProjectChange(String oldCode, String newCode) {
        jdbc.update("insert into biz_trail_record (kind, doc_type, doc_code, project_code, project_codes, "
                + "source, action, payload) values ('FIELD_CHANGE', 'receivable', ?, ?, '[]'::jsonb, "
                + "'USER', 'CORRECT', ?::jsonb)", "TR-" + sfx, newCode,
                "{\"changes\":[{\"field\":\"project\",\"before\":\"" + oldCode
                        + "\",\"after\":\"" + newCode + "\"}]}");
    }

    @Test
    @DisplayName("迁移重放: 回填存量财务事实, 已删/零额/历史证据均不遗漏")
    void migrationBackfillsFinanceFacts() throws Exception {
        long cust = Long.parseLong(pool);
        String expCode = insertProject("PCLSF-ME-" + sfx, "回填专项项目" + sfx, 1, cust);
        jdbc.update("insert into fin_expense (code, kind, project_id, project_code, attribution_month, amount) "
                + "values (?, 'project', ?, ?, '2026-12', 0)", "FYM" + shortSfx(),
                pidOf(expCode), expCode);
        String invCode = insertProject("PCLSF-MI-" + sfx, "回填开票项目" + sfx, 1, cust);
        jdbc.update("insert into fin_invoice (invoice_no, direction, invoice_type, issued_on, amount_incl, "
                + "tax_rate, deduct_type, pay_state, project_id, amount_excl, tax_amount) "
                + "values (?, 1, '专票', DATE '2026-12-01', 106, 0.06, 1, 0, ?, 100, 6)",
                "STK-MI-" + sfx, pidOf(invCode));
        String rcptCode = insertProject("PCLSF-MR-" + sfx, "回填回款项目" + sfx, 1, cust);
        jdbc.update("insert into fin_receivable (code, customer_id, customer_name, project_id, amount, status, "
                + "received_on) values (?, ?, '夹具客户', ?, 100, 2, DATE '2026-12-16')",
                "AR-MR-" + sfx, cust, pidOf(rcptCode));

        reseedFrom("db/migration/V444__project_customer_lock_finance.sql");

        assertThat(factCount(expCode, "project_expense")).isEqualTo(1);
        assertThat(factCount(invCode, "invoice")).isEqualTo(1);
        assertThat(factCount(rcptCode, "receivable")).isEqualTo(1);
        assertThat(factCount(rcptCode, "receipt")).isEqualTo(1);
    }

    private String shortSfx() {
        return sfx.substring(0, Math.min(sfx.length(), 8));
    }

    private int factCount(String code, String lockType) {
        return jdbc.queryForObject("select count(*) from prj_customer_lock f join prj_project p on p.id = f.project_id "
                + "where p.code = ? and f.lock_type = ?", Integer.class, code, lockType);
    }
}
