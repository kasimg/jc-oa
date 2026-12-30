package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ticket 05: 供应商停用资金防线 (审批中/已结算未成单/未付清结算单) 与收款账户改删绑定拦截.
 */
class SupplierMoneyGuardTest extends SettleTestSupport {

    @Test
    void disableBlockedByPendingSettledUnbilledAndOpenBills() {
        insertSupUnique(9101, "停用甲", "联系人甲", "6225000000000001");
        insertApplyRow("SA-G-01", 9101, "停用甲", 1);
        String pending = post("/api/supplier/toggle", Map.of("id", "S-9101"));
        assertThat(code(pending)).isEqualTo("SUP-0031");
        assertThat(message(pending)).contains("审批中结算申请").contains("SA-G-01");
        jdbc.update("update settle_apply set status = 5 where code = 'SA-G-01'");
        String unbilled = post("/api/supplier/toggle", Map.of("id", "S-9101"));
        assertThat(code(unbilled)).isEqualTo("SUP-0031");
        assertThat(message(unbilled)).contains("已结算未成单申请").contains("SA-G-01");
        jdbc.update("update settle_apply set status = 6 where code = 'SA-G-01'");
        assertThat(read(post("/api/supplier/toggle", Map.of("id", "S-9101")), "$.data.status", String.class))
                .isEqualTo("停用");

        insertSupUnique(9102, "停用乙", "联系人乙", "6225000000000002");
        insertBillRow("SB-G-01", 9102, "停用乙", 1L, "6225000000000002", 2);
        String openBill = post("/api/supplier/toggle", Map.of("id", "S-9102"));
        assertThat(code(openBill)).isEqualTo("SUP-0031");
        assertThat(message(openBill)).contains("未付清在用结算单").contains("SB-G-01");
        jdbc.update("update settle_bill set status = 3 where code = 'SB-G-01'");
        assertThat(read(post("/api/supplier/toggle", Map.of("id", "S-9102")), "$.data.status", String.class))
                .isEqualTo("停用");
    }

    @Test
    void bankAccountChangesBlockedWhenBoundToOpenBill() {
        insertSupUnique(9103, "账户甲", "联系人丙", "6225000000000001");
        jdbc.update("update sup_bank_account set branch_no = '000000000000' where supplier_id = 9103");
        Long bankId = jdbc.queryForObject("select id from sup_bank_account where supplier_id = 9103", Long.class);
        insertBillRow("SB-G-02", 9103, "账户甲", bankId, "6225000000000001", 2);

        String changed = post("/api/supplier/save", saveBody("S-9103", "账户甲", "6225000000000002"));
        assertThat(code(changed)).isEqualTo("SUP-0032");
        assertThat(message(changed)).contains("SB-G-02");
        String removed = post("/api/supplier/save", saveBody("S-9103", "账户甲", null));
        assertThat(code(removed)).isEqualTo("SUP-0032");
        String unchanged = post("/api/supplier/save", saveBody("S-9103", "账户甲", "6225000000000001"));
        assertThat(code(unchanged)).as(unchanged).isEqualTo("OK");

        jdbc.update("update settle_bill set status = 3 where code = 'SB-G-02'");
        assertThat(code(post("/api/supplier/save", saveBody("S-9103", "账户甲", "6225000000000002"))))
                .isEqualTo("OK");

        insertSupUnique(9104, "账户乙", "联系人丁", "6225000000000003");
        jdbc.update("update sup_bank_account set branch_no = '000000000000' where supplier_id = 9104");
        assertThat(code(post("/api/supplier/save", saveBody("S-9104", "账户乙", "6225000000000004"))))
                .isEqualTo("OK");
    }

    @Test
    void bankAccountGuardAllowsAddAndDefaultToggleAndKeepsBoundRow() {
        insertSupUnique(9105, "账户丙", "联系人戊", "6225000000000010");
        jdbc.update("update sup_bank_account set branch_no = '000000000000' where supplier_id = 9105");
        Long bankId = jdbc.queryForObject("select id from sup_bank_account where supplier_id = 9105", Long.class);
        insertBillRow("SB-G-05", 9105, "账户丙", bankId, "6225000000000010", 2);

        // 新增账户排到首位 + 原绑定账户切默认：允许，且原绑定账户记录不被移位覆盖
        Map<String, Object> addAndToggle = saveBody("S-9105", "账户丙", null);
        addAndToggle.put("accounts", List.of(
                account("6225000000000011", "账户丙", false),
                account("6225000000000010", "账户丙", true)));
        String saved = post("/api/supplier/save", addAndToggle);
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select account_no_enc from sup_bank_account where id = ?",
                String.class, bankId)).isEqualTo("6225000000000010");
        assertThat(jdbc.queryForObject("select is_default from sup_bank_account where id = ?",
                Boolean.class, bankId)).isTrue();
        assertThat(read(saved, "$.data.accounts.length()", Integer.class)).isEqualTo(2);

        // 默认标记互切（不影响核心身份）：允许
        Map<String, Object> toggle = saveBody("S-9105", "账户丙", null);
        toggle.put("accounts", List.of(
                account("6225000000000010", "账户丙", false),
                account("6225000000000011", "账户丙", true)));
        String toggled = post("/api/supplier/save", toggle);
        assertThat(code(toggled)).as(toggled).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select is_default from sup_bank_account where supplier_id = 9105",
                Boolean.class)).isFalse();

        // 核心身份篡改（开户行 / 联行号 / 户名）：拦截
        assertCoreChangeBlocked("农业银行", "000000000000", "6225000000000010", "账户丙");
        assertCoreChangeBlocked("工商银行桩分行", "111111111111", "6225000000000010", "账户丙");
        assertCoreChangeBlocked("工商银行桩分行", "000000000000", "6225000000000010", "账户丙改名");
    }

    private void assertCoreChangeBlocked(String bank, String bankNo, String acct, String holder) {
        Map<String, Object> body = saveBody("S-9105", "账户丙", null);
        body.put("accounts", List.of(account(bank, bankNo, acct, holder, true)));
        assertThat(code(post("/api/supplier/save", body))).isEqualTo("SUP-0032");
    }

    @Test
    void nonMainBillStillValidatesAllCoreFields() {
        insertSupUnique(9109, "账户庚", "联系人辛", "6225000000000040");
        jdbc.update("update sup_bank_account set branch_no = '000000000000' where supplier_id = 9109");
        insertBillRow("SB-G-09", 9109, "账户庚", 999999L, "6225000000000040", 2);

        Map<String, Object> keep = saveBody("S-9109", "账户庚", null);
        keep.put("accounts", List.of(account("工商银行桩分行", "000000000000",
                "6225000000000040", "账户庚", true)));
        assertThat(code(post("/api/supplier/save", keep))).as("keep all core").isEqualTo("OK");

        assertNonMainCoreBlocked("农业银行", "000000000000", "6225000000000040", "账户庚");
        assertNonMainCoreBlocked("工商银行桩分行", "111111111111", "6225000000000040", "账户庚");
        assertNonMainCoreBlocked("工商银行桩分行", "000000000000", "6225000000000040", "账户庚改名");
    }

    private void assertNonMainCoreBlocked(String bank, String bankNo, String acct, String holder) {
        Map<String, Object> body = saveBody("S-9109", "账户庚", null);
        body.put("accounts", List.of(account(bank, bankNo, acct, holder, true)));
        assertThat(code(post("/api/supplier/save", body))).isEqualTo("SUP-0032");
    }

    @Test
    void unresolvedSnapshotStillChecksBankWithAccount() {
        insertSupUnique(9110, "账户壬", "联系人癸", "6225000000000050");
        insertBillRow("SB-G-10", 9110, "账户壬", 0L, "6225000000000051", 2);
        Map<String, Object> changedBank = saveBody("S-9110", "账户壬", null);
        changedBank.put("accounts", List.of(account("农业银行", "000000000000",
                "6225000000000051", "账户壬", true)));
        assertThat(code(post("/api/supplier/save", changedBank))).isEqualTo("SUP-0032");
        Map<String, Object> sameBank = saveBody("S-9110", "账户壬", null);
        sameBank.put("accounts", List.of(account("工商银行桩分行", "000000000000",
                "6225000000000051", "账户壬", true)));
        assertThat(code(post("/api/supplier/save", sameBank))).isEqualTo("OK");
    }

    @Test
    void bankAccountGuardHandlesMaskedHistoricalSnapshotOnExtraAccount() {
        insertSupUnique(9106, "账户丁", "联系人己", "6225000000000020");
        jdbc.update("update sup_bank_account set branch_no = '000000000000' where supplier_id = 9106");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('supplier', 9106,
                    '{"extraAccounts":[{"bank":"建设银行","bankNo":"123456789012","acct":"6225000000000021","holder":"账户丁","def":false}]}'::jsonb)
                """);
        insertBillRow("SB-G-06", 9106, "账户丁", 0L, "6225****0021", 2);

        // 历史脱敏快照 6225****0021 匹配完整账号：核心身份不变允许保存
        Map<String, Object> keep = saveBody("S-9106", "账户丁", null);
        keep.put("accounts", List.of(
                account("6225000000000020", "账户丁"),
                account("建设银行", "123456789012", "6225000000000021", "账户丁", false)));
        assertThat(code(post("/api/supplier/save", keep))).as("keep masked").isEqualTo("OK");

        // 篡改绑定备用账户户名 → 拦截
        Map<String, Object> tamper = saveBody("S-9106", "账户丁", null);
        tamper.put("accounts", List.of(
                account("6225000000000020", "账户丁"),
                account("建设银行", "123456789012", "6225000000000021", "改名", false)));
        assertThat(code(post("/api/supplier/save", tamper))).isEqualTo("SUP-0032");

        // 删除绑定备用账户 → 拦截
        Map<String, Object> removed = saveBody("S-9106", "账户丁", null);
        assertThat(code(post("/api/supplier/save", removed))).isEqualTo("SUP-0032");
    }

    @Test
    void legacyMaskedSnapshotAndStoredMaskStillMatchCoreFields() {
        insertSupUnique(9111, "账户子", "联系人丑", "6225000000000060");
        jdbc.update("update sup_bank_account set branch_no = '000000000000' where supplier_id = 9111");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('supplier', 9111,
                    '{"extraAccounts":[{"bank":"建设银行","bankNo":"123456789012","acct":"6225****0061","holder":"账户子","def":false}]}'::jsonb)
                """);
        insertBillRow("SB-G-11", 9111, "账户子", 0L, "****0061", 2);
        Map<String, Object> keep = saveBody("S-9111", "账户子", null);
        keep.put("accounts", List.of(
                account("6225000000000060", "账户子"),
                account("建设银行", "123456789012", "6225000000000061", "账户子", false)));
        assertThat(code(post("/api/supplier/save", keep))).as("keep legacy masked").isEqualTo("OK");
        Map<String, Object> tamper = saveBody("S-9111", "账户子", null);
        tamper.put("accounts", List.of(
                account("6225000000000060", "账户子"),
                account("建设银行", "123456789012", "6225000000000061", "改名", false)));
        assertThat(code(post("/api/supplier/save", tamper))).isEqualTo("SUP-0032");
    }

    @Test
    void supplierWriteWaitsOnSupplierRowLock() throws Exception {
        insertSupUnique(9108, "锁行丙", "联系人庚", "6225000000000030");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try (Connection lock = dataSource.getConnection()) {
            lock.setAutoCommit(false);
            try (PreparedStatement ps = lock.prepareStatement(
                    "select id from sup_supplier where id = ? for update")) {
                ps.setLong(1, 9108);
                ps.executeQuery().close();
            }
            Future<String> pending = pool.submit(
                    () -> post("/api/supplier/toggle", Map.of("id", "S-9108")));
            awaitLockWaiter();
            lock.commit();
            String out = pending.get(10, TimeUnit.SECONDS);
            assertThat(code(out)).as(out).isEqualTo("OK");
        } finally {
            pool.shutdownNow();
        }
    }

    private void awaitLockWaiter() throws Exception {
        for (int i = 0; i < 100; i++) {
            Integer waiting = jdbc.queryForObject("select count(*) from pg_stat_activity "
                    + "where state = 'active' and wait_event_type = 'Lock'", Integer.class);
            if (waiting != null && waiting >= 1) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("供应商写请求未进入行锁等待");
    }

    private void insertSupUnique(long id, String name, String contact, String acct) {
        insertSup(id, name, contact, acct);
        jdbc.update("update sup_contact set phone = ? where supplier_id = ?", "1380000" + id, id);
    }

    private static <T> T read(String json, String path, Class<T> type) {
        return JsonPath.parse(json).read(path, type);
    }

    private Map<String, Object> saveBody(String id, String name, String acct) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", id);
        body.put("name", name);
        List<Map<String, Object>> accounts = acct == null ? List.of() : List.of(account(acct, name));
        body.put("accounts", accounts);
        return body;
    }

    private static Map<String, Object> account(String acct, String holder) {
        return account("工商银行桩分行", "000000000000", acct, holder, true);
    }

    private static Map<String, Object> account(String acct, String holder, boolean def) {
        return account("工商银行桩分行", "000000000000", acct, holder, def);
    }

    private static Map<String, Object> account(String bank, String bankNo, String acct,
            String holder, boolean def) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("bank", bank);
        a.put("bankNo", bankNo);
        a.put("acct", acct);
        a.put("holder", holder);
        a.put("def", def);
        return a;
    }

    private void insertApplyRow(String codeValue, long supId, String supName, int status) {
        jdbc.update("""
                insert into settle_apply (code, project_id, project_name, supplier_id, supplier_name,
                    period, pay_month, pay_way, payer_id, payer_name, status, version, amount_total,
                    bonus_total, initiator_name, deleted)
                values (?, 1, '测试项目', ?, ?, '2026-10', '2026-10', 3, 1, '镇江嘉创', ?, 1, 100, 0,
                    '管理员', false)
                """, codeValue, supId, supName, status);
    }

    private void insertBillRow(String codeValue, long supId, String supName, Long accountId,
            String accountSnapshot, int status) {
        jdbc.update("""
                insert into settle_bill (code, supplier_id, supplier_name, payer_id, payer_name,
                    pay_month, periods, amount, bonus, status, is_supplement, stamp_count, invoice_count,
                    generated_by_name, account_id, bank_snapshot, account_snapshot, amount_mid, amount_end,
                    paid_amount, version)
                values (?, ?, ?, 1, '镇江嘉创', '2026-10', '["2026-10"]'::jsonb, 10, 0, ?, false, 0, 0,
                    '测试', ?, '工商银行桩分行', ?, 5, 5, 0, 1)
                """, codeValue, supId, supName, status, accountId, accountSnapshot);
    }
}
