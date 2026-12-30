package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目月度对账台账集成测试夹具 (reconcile ticket 08):
 * 在客户结算期+结算链夹具上补齐 AR 域表清理与台账/下钻/主体汇总读口调用帮手。
 */
@SuppressWarnings("unchecked")
abstract class ReconcileLedgerTestSupport extends SettleCustomerPeriodTestSupport {

    protected static final String LEDGER = "/api/reconcileLedger";
    protected static final String DETAIL = "/api/reconcileLedgerDetail";
    protected static final String ENTITY_SUMMARY = "/api/reconcileEntitySummary";

    @BeforeEach
    void cleanLedgerArTables() {
        cleanTables("fin_receivable_receipt", "fin_receivable_receipt_batch", "fin_ar_log",
                "fin_ar_dunning", "fin_invoice_log", "fin_invoice_settle_link",
                "fin_receivable", "fin_invoice", "fin_cust_map");
        jdbc.update("delete from sys_field_data where biz_object = 'fin_receivable'");
        resetSequence("fin_receivable");
        resetSequence("fin_receivable_receipt");
        resetSequence("fin_receivable_receipt_batch");
        resetSequence("fin_invoice");
        resetSequence("fin_ar_log");
        resetSequence("fin_ar_dunning");
        resetSequence("fin_invoice_log");
        resetSequence("fin_invoice_settle_link");
    }

    protected static final String CUSTOMER_ID = "91880001";

    /** 项目桩: 负责人/商务负责人指定 + 单客户计价行 (ar 可控, 金额=数量×ar) + 可选标签/行业 */
    protected long ledgerProject(long id, String code, String name, String owner, String ar,
            String tagsJson, String industry) {
        return ledgerProjectAs(id, code, name, PM_NICK, owner, ar, tagsJson, industry);
    }

    protected long ledgerProjectAs(long id, String code, String name, String pmName, String owner,
            String ar, String tagsJson, String industry) {
        insertProject(id, code, name, pmName, owner);
        jdbc.update("delete from prj_pricing where project_id = ?", id);
        seedStages();
        setProjectCustomerStages(id, "[\"9201\",\"9202\"]");
        insertCustomerCombo(id, "内容审核", "条", "标注", ar, "Q-01", "");
        if (tagsJson != null) {
            jdbc.update("update prj_project set tags = ?::jsonb where id = ?", tagsJson, id);
        }
        if (industry != null) {
            jdbc.update("update cus_customer set industry = ? where id = 91880001", industry);
        }
        return id;
    }

    protected long ledgerProject(long id, String code, String name, String owner) {
        return ledgerProject(id, code, name, owner, "1", null, null);
    }

    protected List<Map<String, Object>> ledgerRows(String session, String query) {
        String body = getAs(session, LEDGER + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        return rows == null ? null : (List<Map<String, Object>>) rows;
    }

    protected Map<String, Object> ledgerRow(String session, String query, String proj, String month) {
        List<Map<String, Object>> rows = ledgerRows(session, query);
        assertThat(rows).as("rows for " + query).isNotNull();
        return rows.stream().filter(r -> proj.equals(r.get("proj")) && month.equals(r.get("month")))
                .findFirst().orElseThrow(() -> new AssertionError("缺台账行 " + proj + "|" + month
                        + " got " + rows));
    }

    protected List<Map<String, Object>> detailRows(String session, String proj, String month) {
        String body = getAs(session, DETAIL + "?project=" + proj + "&month=" + month);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        return rows == null ? null : (List<Map<String, Object>>) rows;
    }

    protected Map<String, Object> detail(String session, String proj, String month) {
        List<Map<String, Object>> rows = detailRows(session, proj, month);
        assertThat(rows).as("detail rows " + proj + "|" + month).isNotNull().isNotEmpty();
        return rows.get(0);
    }

    protected Map<String, Object> entitySummary(String session, String query) {
        String body = getAs(session, ENTITY_SUMMARY + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows");
    }

    protected Map<String, Object> launchInvoice(String session, String proj, String invoiceNo,
            String issuedOn, String amount, String excl, String taxAmount, String sellerName,
            String sellerTaxId) {
        return launchInvoiceForCustomer(CUSTOMER_ID, session, proj, invoiceNo, issuedOn, amount, excl,
                taxAmount, sellerName, sellerTaxId);
    }

    protected Map<String, Object> launchInvoiceForCustomer(String customer, String session, String proj,
            String invoiceNo, String issuedOn, String amount, String excl, String taxAmount,
            String sellerName, String sellerTaxId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", customer);
        body.put("proj", proj);
        body.put("invoiceNo", invoiceNo);
        body.put("issuedOn", issuedOn);
        body.put("type", "专票");
        body.put("tax", "6%");
        body.put("deduct", "全额抵扣");
        body.put("amount", amount);
        body.put("amountExcl", excl);
        body.put("taxAmount", taxAmount);
        body.put("buyerName", "台账客户");
        body.put("buyerTaxId", "91110000MA0000001A");
        body.put("sellerName", sellerName);
        body.put("sellerTaxId", sellerTaxId);
        body.put("attachment", Map.of("name", "发票原件.jpg", "size", 1024,
                "type", "image/jpeg", "path", "ar/test/" + invoiceNo + ".jpg"));
        String out = postAs(session, "/api/ar/invoice-launch", body);
        assertThat(code(out)).as(out).isEqualTo("OK");
        return dataOf(out);
    }

    protected void linkInvoice(String session, String invoiceId, List<String> settleIds) {
        String out = postAs(session, "/api/ar/invoice-link",
                Map.of("id", invoiceId, "settleIds", settleIds));
        assertThat(code(out)).as(out).isEqualTo("OK");
    }

    protected void confirmPay(String session, String arId, String receivedOn) {
        String out = postAs(session, "/api/ar/confirm-pay",
                Map.of("id", arId, "receivedOn", receivedOn));
        assertThat(code(out)).as(out).isEqualTo("OK");
    }

    protected Map<String, Object> createAndSettleApply(String session, String proj, String supCode,
            String month, Map<String, Object> line) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", proj);
        body.put("sup", supCode);
        body.put("month", month);
        body.put("payMonth", month);
        body.put("payer", "镇江嘉创");
        body.put("way", "月末全付");
        body.put("note", "");
        body.put("asDraft", false);
        body.put("lines", List.of(line));
        String out = postAs(session, "/api/settle/create", body);
        assertThat(code(out)).as(out).isEqualTo("OK");
        Map<String, Object> created = dataOf(out);
        String id = String.valueOf(created.get("id"));
        for (int i = 0; i < 4; i++) {
            assertThat(code(postAs(session, "/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
        }
        return created;
    }

    protected static Map<String, Object> applyLine(String type, int qty, Number price, Integer coef,
            Number bonus) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("type", type);
        line.put("unit", "条");
        line.put("qty", qty);
        line.put("price", price);
        line.put("amount", "");
        line.put("coef", coef);
        line.put("bonus", bonus);
        line.put("note", "");
        return line;
    }

    /** 直插一张结算单并挂申请 (payer 可指定); status 2 待付款 / 3 支付成功 */
    protected long insertLedgerBill(long id, String code, long supId, String supName, String payMonth,
            String amount, int status, String payerName, long payerId) {
        return insertLedgerBill(id, code, supId, supName, payMonth, amount, status, payerName, payerId,
                false);
    }

    /** 直插一张结算单 (isSupplement=true 为补单, 不受供应商×打款主体×付款月首张唯一约束) */
    protected long insertLedgerBill(long id, String code, long supId, String supName, String payMonth,
            String amount, int status, String payerName, long payerId, boolean isSupplement) {
        jdbc.update("""
                insert into settle_bill (id, code, supplier_id, supplier_name, payer_id, payer_name,
                    pay_month, periods, amount, status, stamp_count, invoice_count, generated_by_name,
                    account_id, bank_snapshot, account_snapshot, amount_mid, amount_end, paid_amount,
                    created_by, created_at, updated_at, is_supplement)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::numeric, ?, 0, 0, '张云', 1,
                    '工商银行桩分行', ?, ?::numeric, 0, ?::numeric, ?, ?::timestamptz, now(), ?)
                """, id, code, supId, supName, payerId, payerName, payMonth, "[\"" + payMonth + "\"]",
                amount, status, "4402****0000", amount, status == 3 ? amount : "0", smokeUserId,
                payMonth + "-01 10:00:00+08", isSupplement);
        return id;
    }

    protected void insertLedgerBillPayment(long billId, String payDate, String amount, String note,
            Long reversedPaymentId) {
        jdbc.update("""
                insert into settle_bill_payment (bill_id, pay_date, amount, note, operator_name,
                    created_by, created_at, reversed_payment_id)
                values (?, ?::date, ?::numeric, ?, '财务', ?, now(), ?)
                """, billId, payDate, amount, note, smokeUserId, reversedPaymentId);
    }

    protected String registerPayment(String session, String billCode, String date, Number amount) {
        return postAs(session, "/api/settle/bill-pay-register",
                Map.of("id", billCode, "date", date, "amount", amount, "note", ""));
    }

    protected static Map<String, Object> list(List<?> list, int i) {
        return (Map<String, Object>) list.get(i);
    }

    protected static List<Map<String, Object>> listOf(Object value) {
        return value == null ? List.of() : (List<Map<String, Object>>) value;
    }

    /** 自建角色会话 (指定 base/点集/data_scope): PM 行裁需 data_scope=5 */
    protected String baseSession(String username, String nickname, String base, String pointsJson,
            int dataScope) {
        Long uid = ensureUser(username, nickname, PW);
        String roleKey = "ledger_" + username;
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 994, ?, 0, false)", roleKey, roleKey, dataScope);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', id, "
                + "?::jsonb from sys_role where role_key = ?",
                "{\"base\":\"" + base + "\",\"points\":" + pointsJson + "}", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return loginSession(username, PW);
    }

    protected long applyIdOf(String applyCode) {
        Long id = jdbc.queryForObject("select id from settle_apply where code = ?", Long.class, applyCode);
        return id == null ? 0L : id;
    }

    protected long insertLegacyReceivable(long id, String code, long projectId, String amount,
            int status, String receivedOn) {
        jdbc.update("""
                insert into fin_receivable (id, code, customer_id, customer_name, project_id,
                    project_name, amount, status, received_on)
                OVERRIDING SYSTEM VALUE
                values (?, ?, 91880001, '下钻客户', ?, '下钻项目', ?::numeric, ?, ?::date)
                """, id, code, projectId, amount, status, receivedOn);
        return id;
    }

    protected Long settlePeriodId(String session, String proj, String month, String startOn) {
        Map<String, Object> view = monthView(session, proj, month);
        return periodsOf(view).stream().filter(p -> startOn.equals(p.get("startOn")))
                .findFirst().map(ReconcileLedgerTestSupport::idOf).orElse(null);
    }

    @Override
    protected String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).as(path).isEqualTo(200);
        return resp.getBody();
    }
}
