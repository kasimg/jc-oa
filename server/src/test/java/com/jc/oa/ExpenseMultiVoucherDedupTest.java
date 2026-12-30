package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 同一笔费用多凭证关联与去重 (ticket 05):
 * 先登直接费用后补报销单、先报销后补发票、流水核销与费用实付并存时,
 * 其他应付只计一次成本, 现金沿用流水核销优先、单据只补未核销部分只计一次实付。
 */
@SuppressWarnings("unchecked")
class ExpenseMultiVoucherDedupTest extends ExpenseTestSupport {

    private static final String PROJECT = "PRJ-EXP-MV";
    private static final String NAME = "多凭证去重项目";

    @BeforeEach
    void seedLedgerBase() {
        insertSup(9101, "费用供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProject(9111, PROJECT, NAME, BIZ_NICK);
        assertOk(savePeriod(cookie, PROJECT, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(1000000)));
        insertApply(9301, "SA-2611-MV", 9101, "费用供应商甲", 9111, "2026-11", 5, 1,
                "镇江嘉创", 3, "600000");
        insertLine(9301, "语音转写", "条", "1", "600000", "600000", "0");
    }

    @Test
    void directExpenseThenReimAndSuplementaryVouchersCountCostOnce() {
        String fin = financeSession("exp_fin_mv1");
        String expenseId = createExpense(fin, directBody("50000", null));
        assertNovOther(50000);

        long form = applyReim(PROJECT, NAME, "2026-11-12", "2026-11", "50000");
        approveToEnd(form);
        String reimCode = String.valueOf(reimRow(form).get("id"));
        assertThat(reimRow(form)).containsEntry("state", "待付款");
        // 关联前同一笔费用在直接费用与报销各计一次; 补关联报销单后合并为一笔
        assertNovOther(100000);

        String linked = postAs(fin, LINK, Map.of("id", expenseId, "voucherType", "reim",
                "voucherRef", reimCode, "note", "后补项目报销单"));
        assertOk(linked);
        assertNovOther(50000);
        assertOk(postAs(fin, LINK, Map.of("id", expenseId, "voucherType", "invoice",
                "voucherRef", "FP-2026-001", "amount", "50000", "note", "后补发票")));
        assertOk(postAs(fin, LINK, Map.of("id", expenseId, "voucherType", "other",
                "voucherRef", "合同HT-2026-09", "note", "补充凭证")));
        // 重复关联同一张发票被拒
        assertThat(code(postAs(fin, LINK, Map.of("id", expenseId, "voucherType", "invoice",
                "voucherRef", "FP-2026-001")))).isEqualTo("EXP-0021");

        Map<String, Object> row = expenseRow(fin, expenseId);
        List<Map<String, Object>> vouchers = (List<Map<String, Object>>) row.get("vouchers");
        assertThat(vouchers).extracting(v -> v.get("type"))
                .contains("reim", "invoice", "other");
        assertNovOther(50000);
        assertSummaries(50000);
    }

    @Test
    void reimFirstThenInvoiceLinkedThroughExpenseCountsOnce() {
        String fin = financeSession("exp_fin_mv2");
        long form = applyReim(PROJECT, NAME, "2026-11-12", "2026-11", "50000");
        approveToEnd(form);
        String reimCode = String.valueOf(reimRow(form).get("id"));
        assertNovOther(50000);

        // 先报销后补发票: 补登同一笔费用的直接费用记录并关联原报销单与发票, 其他应付仍只计一次
        Map<String, Object> body = directBody("50000", reimCode);
        String expenseId = createExpense(fin, body);
        assertNovOther(50000);
        assertOk(postAs(fin, LINK, Map.of("id", expenseId, "voucherType", "invoice",
                "voucherRef", "FP-2026-002", "amount", "50000", "note", "后补发票")));
        assertNovOther(50000);

        Map<String, Object> row = expenseRow(fin, expenseId);
        List<Map<String, Object>> vouchers = (List<Map<String, Object>>) row.get("vouchers");
        assertThat(vouchers).extracting(v -> v.get("ref"))
                .contains(reimCode, "FP-2026-002");
        assertThat(row).containsEntry("version", 3);
    }

    @Test
    void flowWriteoffWinsOverExpenseActualPaymentAndSupplementsUnmatchedRemainder() {
        String fin = financeSession("exp_fin_mv3");
        insertTestAccountAndFlow(9591, "2026-12-08", "50000", "设备采购付款");
        insertTestAccountAndFlow(9592, "2026-12-11", "20000", "软件服务首款");

        // 1) 费用实付 50000 + 流水全额核销 50000: 现金只计一次 50000
        String fullId = createExpense(fin, Map.of(
                "kind", "project", "project", PROJECT, "attributionMonth", "2026-11",
                "occurredOn", "2026-11-15", "amount", "50000", "category", "设备采购",
                "remark", "全额流水核销", "paidOn", "2026-12-10", "paidAmount", "50000"));
        assertWriteOff(fin, "BF-9591", fullId, "50000");

        // 2) 费用实付 40000 + 流水部分核销 20000: 流水计 20000, 单据只补未核销 20000
        String partId = createExpense(fin, Map.of(
                "kind", "project", "project", PROJECT, "attributionMonth", "2026-11",
                "occurredOn", "2026-11-16", "amount", "40000", "category", "软件服务",
                "remark", "部分流水核销", "paidOn", "2026-12-12", "paidAmount", "40000"));
        assertWriteOff(fin, "BF-9592", partId, "20000");
        assertCashDedup(fin, fullId, partId);
        Map<String, Object> row = expenseRow(fin, fullId);
        List<Map<String, Object>> vouchers = (List<Map<String, Object>>) row.get("vouchers");
        assertThat(vouchers).anySatisfy(v -> assertThat(v).containsEntry("type", "bank_flow")
                .containsEntry("ref", "BF-9591").containsEntry("amount", "50000.00"));
    }

    private void assertCashDedup(String fin, String fullId, String partId) {
        List<Map<String, Object>> cash = cashRows(fin);
        assertThat(cash.stream().filter(r -> "2026-12-08".equals(r.get("date"))
                && "流水核销".equals(r.get("src"))).findFirst().orElseThrow())
                .containsEntry("amount", 50000).containsEntry("proj", PROJECT);
        assertThat(cash.stream().filter(r -> "2026-12-11".equals(r.get("date"))
                && "流水核销".equals(r.get("src"))).findFirst().orElseThrow())
                .containsEntry("amount", 20000).containsEntry("proj", PROJECT);
        // fullId 实付已被流水全额覆盖, 不再出单据挂载行; partId 只出未核销 20000 且落在真实付款日
        assertThat(cash).noneMatch(r -> "单据挂载".equals(r.get("src"))
                && "2026-12-10".equals(r.get("date")));
        assertThat(cash.stream().filter(r -> "单据挂载".equals(r.get("src"))
                && "2026-12-12".equals(r.get("date"))).findFirst().orElseThrow())
                .containsEntry("amount", 20000).containsEntry("proj", PROJECT);
        // 按单核销合计行供前端单据挂载腿去重
        assertThat(cash.stream().filter(r -> "核销合计".equals(r.get("src"))
                && fullId.equals(r.get("doc"))).findFirst().orElseThrow())
                .containsEntry("amount", 50000);
        assertThat(cash.stream().filter(r -> "核销合计".equals(r.get("src"))
                && partId.equals(r.get("doc"))).findFirst().orElseThrow())
                .containsEntry("amount", 20000);
    }

    private Map<String, Object> directBody(String amount, String reim) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("kind", "project");
        body.put("project", PROJECT);
        body.put("attributionMonth", "2026-11");
        body.put("occurredOn", "2026-11-15");
        body.put("amount", amount);
        body.put("category", "设备采购");
        body.put("remark", "直接登记项目专项费用");
        if (reim != null) {
            body.put("reim", reim);
        }
        return body;
    }

    private void assertWriteOff(String fin, String flowId, String docId, String amount) {
        String resp = postAs(fin, "/api/bank/writeoff", Map.of("flowId", flowId,
                "kind", "费用付款", "docId", docId, "proj", PROJECT,
                "basis", "费用付款核销", "amount", amount));
        assertOk(resp);
        Map<String, Object> flow = dataOf(resp);
        assertThat(flow).containsEntry("state", "已核销").containsEntry("writeOffTo", docId)
                .containsEntry("proj", PROJECT);
    }

    private void insertTestAccountAndFlow(long flowId, String date, String amount, String summary) {
        if (jdbc.queryForObject("select count(*) from bank_account where id = ?", Long.class,
                BANK_ACCOUNT_ID) == 0) {
            jdbc.update("""
                    insert into bank_account (id, payer, bank, short_name, balance)
                    OVERRIDING SYSTEM VALUE values (?, '镇江嘉创', '工商银行', '费用测试户', 100000)
                    """, BANK_ACCOUNT_ID);
        }
        jdbc.update("""
                insert into bank_flow (id, bank_account_id, trade_date, direction, amount, summary,
                    counterparty, node_id, src, corrected)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?::date, 1, ?::numeric, ?, '设备供应商', null, 0, false)
                """, flowId, BANK_ACCOUNT_ID, date, amount, summary);
    }

    private void assertNovOther(int other) {
        assertThat(ledgerValue("2026-11", PROJECT, "otherPayable")).isEqualTo(money(other));
        assertThat(ledgerValue("2026-11", PROJECT, "projectPayable"))
                .isEqualTo(money(600000L + other));
        assertThat(ledgerValue("2026-11", PROJECT, "projectBalance"))
                .isEqualTo(money(400000L - other));
    }

    private void assertSummaries(int other) {
        Map<String, Object> biz = rowsOf(getAs(cookie,
                "/api/settleBizSummary?project=" + PROJECT + "&month=2026-11"));
        assertThat(biz).containsEntry("otherPayable", money(other))
                .containsEntry("payable", money(600000L + other))
                .containsEntry("balance", money(400000L - other));
    }

    private static String money(long value) {
        return BigDecimal.valueOf(value).setScale(2).toPlainString();
    }
}
