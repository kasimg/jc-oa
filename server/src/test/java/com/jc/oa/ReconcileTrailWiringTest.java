package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 统一业务留痕接入回归 (ticket 02 复核补齐): 独立应收录入/录入完成写 RECEIVABLE 留痕;
 * 供应商结算申请提交/审批/驳回、成单、付款登记、红冲、作废与已结算后驳回均在业务同事务落
 * supplier-visible 执行侧记录, 门户时间线只读本家执行侧且不带客户侧金额/内部原因。
 */
@SuppressWarnings("unchecked")
class ReconcileTrailWiringTest extends ReconcileExceptionTestSupport {

    private static final String SUP_CODE = "S-9101";

    @BeforeEach
    void seedTrailFixtures() {
        insertSup(9101, "留痕供应商", "张三", "4402****9101");
    }

    @Test
    void standaloneReceivableCreateAndFinishEntryWriteReceivableTrail() {
        ledgerProject(9151, "PRJ-ARTR", "留痕应收项目", BIZ_NICK);
        String created = postAs(cookie, "/api/ar/manual-entry", Map.of(
                "customer", CUSTOMER_ID, "proj", "PRJ-ARTR", "amount", "88.88",
                "invoice", "", "due", "2026-12-20", "remark", "手工录入"));
        assertThat(code(created)).as(created).isEqualTo("OK");
        Map<String, Object> ar = dataOf(created);
        String codeNo = String.valueOf(ar.get("id"));
        List<Map<String, Object>> createRows = trailRows("receivable", codeNo);
        assertThat(createRows).extracting(r -> r.get("action")).contains("CREATE");
        Map<String, Object> createStatus = createRows.stream()
                .filter(r -> "STATUS_CHANGE".equals(r.get("kind"))).findFirst().orElseThrow();
        assertThat(payloadOf(createStatus)).containsEntry("fromStatus", "")
                .containsEntry("toStatus", "已录入");

        jdbc.update("""
                insert into fin_receivable (id, code, customer_id, customer_name, project_id,
                    project_name, amount, status, due_on)
                OVERRIDING SYSTEM VALUE values (9401, 'AR-2612-FIN', 91880001, '结算兜底客户',
                    9151, '留痕应收项目', 10.00, 0, null)
                """);
        String finished = postAs(cookie, "/api/ar/finish-entry",
                Map.of("id", "AR-2612-FIN", "invoice", "FIN-001", "due", "2026-12-30"));
        assertThat(code(finished)).as(finished).isEqualTo("OK");
        List<Map<String, Object>> updateRows = trailRows("receivable", "AR-2612-FIN");
        Map<String, Object> status = updateRows.stream()
                .filter(r -> "STATUS_CHANGE".equals(r.get("kind"))).findFirst().orElseThrow();
        assertThat(payloadOf(status)).containsEntry("fromStatus", "整理中")
                .containsEntry("toStatus", "已录入");
        Map<String, Object> changes = updateRows.stream()
                .filter(r -> "FIELD_CHANGE".equals(r.get("kind"))).findFirst().orElseThrow();
        String payload = String.valueOf(changes.get("payload"));
        assertThat(payload).contains("\"invoiceNo\"", "FIN-001", "\"dueOn\"", "2026-12-30");
    }

    @Test
    void supplierSettlementTrailCoversApplyBillPaymentsVoidRejectAndPortalVisibility() {
        TrailSeed seed = seedSettlementApply();
        String applyCode = seed.applyCode();

        String supplier = supplierSession();
        String gen = postAs(supplier, "/api/settle/bill-generate",
                Map.of("sup", SUP_CODE, "acct", "4402****9101"));
        assertThat(code(gen)).as(gen).isEqualTo("OK");
        String billCode = JsonPath.parse(gen).read("$.data.created[0].id", String.class);
        assertBillCreatedTrail(billCode);

        jdbc.update("update settle_bill set status = 2 where code = ?", billCode);
        String paid = postAs(cookie, "/api/settle/bill-pay-register",
                Map.of("id", billCode, "date", "2026-12-05", "amount", 40, "note", "首笔付款"));
        assertThat(code(paid)).as(paid).isEqualTo("OK");
        assertPaymentRegisterTrail(billCode);

        Long paymentId = jdbc.queryForObject("select id from settle_bill_payment where bill_id = "
                + "(select id from settle_bill where code = ?) order by id limit 1", Long.class, billCode);
        String reversed = postAs(cookie, "/api/settle/bill-pay-reverse",
                Map.of("id", billCode, "paymentId", paymentId, "note", "金额记错红冲"));
        assertThat(code(reversed)).as(reversed).isEqualTo("OK");
        assertReversalTrail(billCode);

        String voided = postAs(cookie, "/api/settle/bill-void",
                Map.of("id", billCode, "note", "账户变更作废"));
        assertThat(code(voided)).as(voided).isEqualTo("OK");
        assertVoidTrail(billCode);

        String rejected = postAs(cookie, "/api/settle/reject",
                Map.of("id", applyCode, "note", "财务驳回重办"));
        assertThat(code(rejected)).as(rejected).isEqualTo("OK");
        assertAfterSettleRejectTrail(applyCode);
        assertApplyTrail(applyCode);
        assertSupplierTimeline(supplier, applyCode, billCode, seed.periodId());
    }

    private TrailSeed seedSettlementApply() {
        bizCookie();
        ledgerProjectAs(9161, "PRJ-STL-TR", "留痕结算项目", PM_NICK, BIZ_NICK, "1", null, null);
        insertSupItem(9161, 9101, "语音转写", "条", "");
        Long periodId = savePeriodQty(cookie, "PRJ-STL-TR", "2026-11", "2026-11-01",
                "2026-11-30", 999);
        Map<String, Object> created = createAndSettleApply(cookie, "PRJ-STL-TR", SUP_CODE,
                "2026-11", applyLine("语音转写", 1, 100, 100, 0));
        return new TrailSeed(String.valueOf(created.get("id")), periodId);
    }

    private record TrailSeed(String applyCode, Long periodId) { }

    private void assertApplyTrail(String applyCode) {
        List<Map<String, Object>> rows = trailRows("settle_apply", applyCode);
        assertThat(rows).isNotEmpty();
        assertThat(rows).allSatisfy(r -> {
            assertThat(r.get("visibility")).isEqualTo("SUPPLIER");
            assertThat(r.get("supplier_code")).isEqualTo(SUP_CODE);
        });
        assertThat(rows).extracting(r -> r.get("action"))
                .contains("SUBMIT", "PASS", "CONFIRM", "REJECT");
        assertThat(rows).extracting(r -> payloadOf(r).get("toStatus"))
                .contains("待商务审批", "已结算", "已回退");
    }

    private void assertBillCreatedTrail(String billCode) {
        List<Map<String, Object>> rows = trailRows("settle_bill", billCode);
        Map<String, Object> created = rows.stream().filter(r -> "CREATE".equals(r.get("action")))
                .findFirst().orElseThrow();
        assertThat(created.get("visibility")).isEqualTo("SUPPLIER");
        assertThat(created.get("supplier_code")).isEqualTo(SUP_CODE);
        assertThat(String.valueOf(created.get("project_codes"))).contains("PRJ-STL-TR");
        assertThat(payloadOf(created)).containsEntry("fromStatus", "").containsEntry("toStatus", "待财务审批");
    }

    private void assertPaymentRegisterTrail(String billCode) {
        List<Map<String, Object>> pays = trailRows("settle_payment", billCode);
        Map<String, Object> pay = pays.stream().filter(r -> "PAY_REGISTER".equals(r.get("action")))
                .findFirst().orElseThrow();
        assertThat(pay.get("visibility")).isEqualTo("SUPPLIER");
        assertThat(payloadOf(pay)).containsEntry("fromStatus", "").containsEntry("toStatus", "已登记");
        Map<String, Object> bill = trailRows("settle_bill", billCode).stream()
                .filter(r -> "PAY_REGISTER".equals(r.get("action"))).findFirst().orElseThrow();
        assertThat(payloadOf(bill)).containsEntry("fromStatus", "待付款").containsEntry("toStatus", "支付中");
    }

    private void assertReversalTrail(String billCode) {
        List<Map<String, Object>> bills = trailRows("settle_bill", billCode);
        Map<String, Object> status = bills.stream().filter(r -> "PAY_REVERSE".equals(r.get("action"))
                && "STATUS_CHANGE".equals(r.get("kind"))).findFirst().orElseThrow();
        assertThat(payloadOf(status)).containsEntry("fromStatus", "支付中")
                .containsEntry("toStatus", "待付款");
        Map<String, Object> change = bills.stream().filter(r -> "PAY_REVERSE".equals(r.get("action"))
                && "FIELD_CHANGE".equals(r.get("kind"))).findFirst().orElseThrow();
        assertThat(String.valueOf(change.get("payload"))).contains("paidAmount", "40.00", "0.00");
        assertThat(change.get("reason")).isEqualTo("金额记错红冲");
        Map<String, Object> payment = trailRows("settle_payment", billCode).stream()
                .filter(r -> "PAY_REVERSE".equals(r.get("action"))).findFirst().orElseThrow();
        assertThat(payloadOf(payment)).containsEntry("toStatus", "已红冲");
    }

    private void assertVoidTrail(String billCode) {
        Map<String, Object> voided = trailRows("settle_bill", billCode).stream()
                .filter(r -> "VOID".equals(r.get("action"))).findFirst().orElseThrow();
        assertThat(voided.get("visibility")).isEqualTo("SUPPLIER");
        assertThat(payloadOf(voided)).containsEntry("fromStatus", "待付款")
                .containsEntry("toStatus", "已退回");
        assertThat(voided.get("reason")).isEqualTo("账户变更作废");
    }

    private void assertAfterSettleRejectTrail(String applyCode) {
        Map<String, Object> rejected = trailRows("settle_apply", applyCode).stream()
                .filter(r -> "REJECT".equals(r.get("action"))).reduce((a, b) -> b).orElseThrow();
        assertThat(payloadOf(rejected)).containsEntry("fromStatus", "已结算")
                .containsEntry("toStatus", "已回退");
        assertThat(rejected.get("reason")).isEqualTo("财务驳回重办");
    }

    private void assertSupplierTimeline(String supplier, String applyCode, String billCode,
            Long periodId) {
        String body = getAs(supplier, "/api/bizTimeline");
        assertThat(code(body)).as(body).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows", List.class);
        assertThat(rows).extracting(r -> r.get("docCode")).contains(applyCode, billCode);
        assertThat(rows).extracting(r -> r.get("docType")).containsOnly(
                "settle_apply", "settle_bill", "settle_payment");
        assertThat(body).doesNotContain("CS-" + periodId, "客户结算", "999.00",
                "财务驳回重办", "金额记错红冲");
        assertThat(rows).allSatisfy(r -> assertThat(String.valueOf(r.get("reason"))).isEmpty());
    }

    private List<Map<String, Object>> trailRows(String docType, String docCode) {
        return jdbc.queryForList("select doc_type, doc_code, kind, action, visibility, supplier_code, "
                + "project_code, project_codes, reason, payload::text as payload from biz_trail_record "
                + "where doc_type = ? and doc_code = ? order by id", docType, docCode);
    }

    private static Map<String, Object> payloadOf(Map<String, Object> row) {
        return JsonPath.parse(String.valueOf(row.get("payload"))).read("$");
    }

    private String supplierSession() {
        Long userId = ensureUser("trail_wire_sup", "留痕供应商门户", SMOKE_PASSWORD);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9101 and is_main = true",
                userId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = 'trail_wire_sup' and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """);
        return loginSession("trail_wire_sup", SMOKE_PASSWORD);
    }
}
