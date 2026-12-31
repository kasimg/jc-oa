package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商应付累计、整单付清归月与项目未付清余额验收 (ticket 06):
 * T10 同项目多家供应商已结算应付/审批中待结算/草稿回退剔除 + PM 权限内执行明细与计算依据;
 * T11 跨项目合并结算单部分付款不分摊、整单付清按实际付清月归集、历史月末余额保留、补登按真实付款日;
 * T01 11 月申请 12 月付清/次月补登不重复入账。
 */
class SettlePayableLedgerTest extends SettleChainSupport {

    private record T10Seed(String settledA, String settledB, String pendingId) { }

    private static final String PM_USER = "pay_pm_view";
    private static final String PM_NICK = "链测·" + PM_USER;

    @BeforeEach
    void seedBase() {
        insertSup(9101, "应付供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "应付供应商乙", "李四", "4402****9102");
        jdbc.update("update sup_contact set phone = '13800009102' where supplier_id = 9102");
    }

    @Test
    void t10ProjectPayableAndPendingWithPmExecutionBasis() {
        T10Seed fx = seedT10();
        Map<String, Object> row = rowOf(payableRows("?month=2026-11"), "PRJ-T10", "2026-11");
        assertThat(row).containsEntry("supplierPayable", "100.00")
                .containsEntry("pendingTotal", "15.00")
                .containsEntry("supplierPaid", "0.00")
                .containsEntry("projectUnsettled", "100.00");
        List<Map<String, Object>> applies = list(row.get("applies"));
        assertThat(applies).extracting(a -> a.get("id"))
                .containsExactlyInAnyOrder(fx.settledA(), fx.settledB(), fx.pendingId());
        Map<String, Object> lineA = list(applies.stream()
                .filter(a -> fx.settledA().equals(a.get("id"))).findFirst().orElseThrow().get("lines")).get(0);
        assertThat(lineA).containsEntry("coef", 50).containsEntry("finalAmount", "60.00")
                .containsEntry("bonus", "0.00");
        Map<String, Object> calc = map(lineA.get("calc"));
        assertThat(calc).containsEntry("ruleVersion", "MONEY_RULE_V1")
                .containsEntry("rawProduct", "120").containsEntry("scaledPreRound", "60")
                .containsEntry("roundedAmount", "60.00").containsEntry("finalAmount", "60.00");
        // 草稿与已回退都不进应付/待结算明细
        assertThat(applies.stream().map(a -> a.get("id")))
                .doesNotContain("SA-2611-D01", "SA-2611-R01");

        // 审批中申请变成已结算后, 应付含该单且只计一次 (115 / 待结算 0)
        jdbc.update("update settle_apply set status = 5 where code = ?", fx.pendingId());
        Map<String, Object> moved = rowOf(payableRows("?month=2026-11"), "PRJ-T10", "2026-11");
        assertThat(moved).containsEntry("supplierPayable", "115.00")
                .containsEntry("pendingTotal", "0.00");
        assertThat(list(moved.get("applies")).stream().filter(a -> fx.pendingId().equals(a.get("id")))).hasSize(1);

        // PM 仅见自己负责的项目行, 且可见执行明细/系数/奖惩/计算依据
        assertPmBasis(fx.settledA());
    }

    @Test
    void afterSettleRejectUpdatesPayableWithoutDoubleCount() {
        insertProject(9101, "PRJ-REJ", "后驳项目");
        insertSupItem(9101, 9101, "语音转写", "条", "");
        insertApply(9301, "SA-2611-REJ", 9101, "应付供应商甲", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "80");
        insertLine(9301, "语音转写", "条", "1", "80", "80", "0");
        Map<String, Object> before = rowOf(payableRows("?month=2026-11"), "PRJ-REJ", "2026-11");
        assertThat(before).containsEntry("supplierPayable", "80.00").containsEntry("supplierPaid", "0.00");
        assertThat(code(post("/api/settle/reject", Map.of("id", "SA-2611-REJ", "note", "金额有误"))))
                .isEqualTo("OK");
        assertThat(payableRows("?month=2026-11")).isEmpty();
        assertThat(supplierBalances("?month=2026-11")).isEmpty();
        assertThat(code(post("/api/settle/resubmit", Map.of("id", "SA-2611-REJ")))).isEqualTo("OK");
        for (int i = 0; i < 4; i++) {
            assertThat(code(post("/api/settle/pass", Map.of("id", "SA-2611-REJ")))).isEqualTo("OK");
        }
        Map<String, Object> after = rowOf(payableRows("?month=2026-11"), "PRJ-REJ", "2026-11");
        assertThat(after).containsEntry("supplierPayable", "80.00").containsEntry("pendingTotal", "0.00");
        assertThat(supplierBalances("?month=2026-11").get(0))
                .containsEntry("settledTotal", "80.00").containsEntry("actualUnpaidBalance", "80.00");
    }

    private T10Seed seedT10() {
        insertProject(9101, "PRJ-T10", "T10 项目", PM_NICK, SMOKE_NAME);
        insertSupItem(9101, 9101, "语音转写", "条", "");
        insertSupItem(9101, 9102, "语音转写", "条", "");
        String settledA = createAndSettle("S-9101", "2026-11", line("语音转写", 1, 120, 50, 0));
        String settledB = createAndSettle("S-9102", "2026-11", line("语音转写", 1, 40, 100, 0));
        String pendingId = (String) createSubmitted("S-9101", "2026-11", line("语音转写", 1, 15, 100, 0)).get("id");
        insertApply(9301, "SA-2611-D01", 9101, "应付供应商甲", 9101, "2026-11", 0, 1, "镇江嘉创", 3, "99");
        insertApply(9302, "SA-2611-R01", 9101, "应付供应商甲", 9101, "2026-11", 6, 2, "镇江嘉创", 3, "88");
        // 第二个项目: 仅给全量角色看, PM 在权限外
        insertProject(9102, "PRJ-T10B", "T10 别家项目", "链测·other_pm", SMOKE_NAME);
        insertApply(9303, "SA-2611-B01", 9102, "应付供应商乙", 9102, "2026-11", 5, 1, "镇江嘉创", 3, "500");
        return new T10Seed(settledA, settledB, pendingId);
    }

    private void assertPmBasis(String settledA) {
        String pm = minePmSession(PM_USER, PM_NICK);
        List<Map<String, Object>> pmRows = payableRowsAs(pm, "?month=2026-11");
        assertThat(pmRows).extracting(r -> r.get("proj")).containsExactly("PRJ-T10");
        Map<String, Object> pmRow = pmRows.get(0);
        assertThat(pmRow).containsEntry("supplierPayable", "115.00");
        Map<String, Object> pmCalc = map(list(list(pmRow.get("applies")).stream()
                .filter(a -> settledA.equals(a.get("id"))).findFirst().orElseThrow().get("lines")).get(0)
                .get("calc"));
        assertThat(pmCalc).containsEntry("ruleVersion", "MONEY_RULE_V1")
                .containsEntry("scaledPreRound", "60").containsEntry("finalAmount", "60.00");
    }

    @Test
    void t11AndT01CombinedBillAttributionBackfillAndBalances() {
        insertProject(9101, "PRJ-A", "甲项目");
        insertProject(9102, "PRJ-B", "乙项目");
        insertApply(9301, "SA-2611-101", 9101, "应付供应商甲", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "60");
        insertLine(9301, "语音转写", "条", "1", "60", "60", "0");
        insertApply(9302, "SA-2611-102", 9101, "应付供应商甲", 9102, "2026-11", 5, 1, "镇江嘉创", 3, "40");
        insertLine(9302, "语音转写", "条", "1", "40", "40", "0");
        insertBill(9501, "SB-2611-S9101", 9101, "应付供应商甲", "2026-11", "100", "100", "0", 2, null, null);
        insertBillApply(9501, 9301);
        insertBillApply(9501, 9302);
        assertThat(code(register("SB-2611-S9101", "2026-11-28", 30))).isEqualTo("OK");
        // 次月补登 12 月真实付款: 操作时间在 1 月, 归月仍按实际打款日 2026-12-10
        OaTime.pinForTest(LocalDateTime.of(2027, 1, 5, 10, 0));
        assertThat(code(register("SB-2611-S9101", "2026-12-10", 70))).isEqualTo("OK");
        OaTime.pinForTest(null);

        assertT11Rows(payableRows("?from=2026-11&to=2026-12"));
        assertT11Balances();
    }

    private void assertT11Rows(List<Map<String, Object>> rows) {
        Map<String, Object> aNov = rowOf(rows, "PRJ-A", "2026-11");
        Map<String, Object> bNov = rowOf(rows, "PRJ-B", "2026-11");
        assertThat(aNov).containsEntry("supplierPayable", "60.00").containsEntry("supplierPaid", "0.00")
                .containsEntry("projectUnsettled", "60.00");
        assertThat(bNov).containsEntry("supplierPayable", "40.00").containsEntry("supplierPaid", "0.00")
                .containsEntry("projectUnsettled", "40.00");
        Map<String, Object> aDec = rowOf(rows, "PRJ-A", "2026-12");
        Map<String, Object> bDec = rowOf(rows, "PRJ-B", "2026-12");
        assertThat(aDec).containsEntry("supplierPayable", "0.00").containsEntry("supplierPaid", "60.00")
                .containsEntry("projectUnsettled", "0.00");
        assertThat(bDec).containsEntry("supplierPayable", "0.00").containsEntry("supplierPaid", "40.00")
                .containsEntry("projectUnsettled", "0.00");
        Map<String, Object> paid = list(aDec.get("paidDetails")).get(0);
        assertThat(paid).containsEntry("bill", "SB-2611-S9101").containsEntry("apply", "SA-2611-101")
                .containsEntry("amount", "60.00").containsEntry("paidDate", "2026-12-10")
                .containsEntry("paidMonth", "2026-12").containsEntry("paidDateStatus", "已核实");
        // 两月发生额合计实付 100; 补登月 (2027-01) 不重复入账
        java.math.BigDecimal sum = rows.stream().map(r -> new java.math.BigDecimal((String) r.get("supplierPaid")))
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        assertThat(sum).isEqualByComparingTo("100");
        assertThat(payableRows("?month=2027-01")).isEmpty();
    }

    private void assertT11Balances() {
        // 实际打款按实际付款日: 11 月 30, 12 月 70
        Map<String, Object> balNov = supplierBalances("?month=2026-11").get(0);
        assertThat(balNov).containsEntry("paidInPeriod", "30.00")
                .containsEntry("billUnpaidBalance", "70.00")
                .containsEntry("actualUnpaidBalance", "70.00")
                .containsEntry("formedUnpaid", "0.00").containsEntry("partialRemaining", "70.00");
        Map<String, Object> balDec = supplierBalances("?month=2026-12").get(0);
        assertThat(balDec).containsEntry("paidInPeriod", "70.00")
                .containsEntry("billUnpaidBalance", "0.00")
                .containsEntry("actualUnpaidBalance", "0.00");
        Map<String, Object> balRange = supplierBalances("?from=2026-11&to=2026-12").get(0);
        assertThat(balRange).containsEntry("paidInPeriod", "100.00")
                .containsEntry("actualUnpaidBalance", "0.00");
    }

    // ---------- 夹具 ----------

    private String minePmSession(String username, String nickname) {
        Long uid = ensureUser(username, nickname, SMOKE_PASSWORD);
        String roleKey = "pay_" + username + "_r";
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 994, 5, 0, false)", roleKey, roleKey);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', id, "
                + "'{\"base\":\"pm\",\"points\":[\"act:project.tab.pm\"]}'::jsonb from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return loginSession(username, SMOKE_PASSWORD);
    }

    private String createAndSettle(String sup, String month, Map<String, Object> line) {
        String id = (String) createSubmitted(sup, month, line).get("id");
        for (int i = 0; i < 4; i++) {
            assertThat(code(post("/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
        }
        return id;
    }

    private Map<String, Object> createSubmitted(String sup, String month, Map<String, Object> line) {
        String out = post("/api/settle/create", Map.of("proj", "PRJ-T10", "sup", sup, "month", month,
                "payMonth", "2026-12", "payer", "镇江嘉创", "way", "月末全付", "note", "",
                "asDraft", false, "lines", List.of(line)));
        assertThat(code(out)).as(out).isEqualTo("OK");
        return JsonPath.parse(out).read("$.data");
    }

    private static Map<String, Object> line(String type, int qty, int price, int coef, int bonus) {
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

    private String register(String billCode, String date, int amount) {
        return post("/api/settle/bill-pay-register",
                Map.of("id", billCode, "date", date, "amount", amount, "note", ""));
    }

    private List<Map<String, Object>> payableRows(String query) {
        return payableRowsAs(cookie, query);
    }

    private List<Map<String, Object>> payableRowsAs(String session, String query) {
        String body = getAs(session, "/api/settlePayableRows" + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows");
    }

    private List<Map<String, Object>> supplierBalances(String query) {
        String body = get("/api/settleSupplierBalances" + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows");
    }

    private String getAs(String session, String path) {
        var resp = rest.exchange(path, org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private static Map<String, Object> rowOf(List<Map<String, Object>> rows, String proj, String month) {
        return rows.stream().filter(r -> proj.equals(r.get("proj")) && month.equals(r.get("month")))
                .findFirst().orElseThrow(() -> new AssertionError("缺行 " + proj + "|" + month + " got " + rows));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object value) {
        return (List<Map<String, Object>>) value;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }
}
