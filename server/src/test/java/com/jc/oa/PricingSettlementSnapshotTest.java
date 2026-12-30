package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商结算适配计价变更 (ticket 03) 真实 HTTP 全链: 新申请按可用明细发起并快照参考价,
 * 发起后调价/停用不改变审批中/已结算申请与成单/门户/导出的单位、数量、参考依据、执行结算单价及金额;
 * 供应商门户看不到客户侧报价.
 */
@SuppressWarnings("unchecked")
class PricingSettlementSnapshotTest extends PricingAvailabilitySupport {

    private static final String T1 = "语音转写";
    private static final String U1 = "条";
    private static final String T2 = "文本情感";
    private static final String U2 = "张";
    private static final String T3 = "视频标注";
    private static final String U3 = "帧";
    private static final String PWD = "SettleSmoke123";
    private static final List<String> SNAPSHOT_KEYS = List.of("comboId", "type", "unit", "stage",
            "qty", "price", "amount", "listPrice", "finalAmount", "bonus", "coef", "queue",
            "pricingRemark", "priceEdited", "amountEdited", "note");

    private record Scenario(String code, String name, String cs, String stage, String cp,
            String d1, String d2, String d3, String sup, long supId) {
    }

    @Test
    void applySnapshotsReferencePriceAndSurvivesPriceChangeDisableThroughBillPortalAndExport() throws Exception {
        Scenario s = setup("快照", 8811);
        String portal = portalSession(s);
        String created = post("/api/settle/create", applyBody(s, false, List.of(
                line(s.d1(), T1, U1, s.stage(), 10, 3, "3"),
                line(s.d2(), T2, U2, s.stage(), 5, 4, "4"),
                line(s.d3(), T3, U3, s.stage(), 2, 1.5, ""))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        String applyId = JsonPath.parse(created).read("$.data.id", String.class);
        List<Map<String, Object>> before = JsonPath.parse(created).read("$.data.lines");
        assertThat(before).extracting(l -> l.get("listPrice")).containsExactly("3", "4", "");
        assertThat(before).extracting(l -> l.get("price")).containsExactly("3", "4", "1.5");

        changePricesAndDisable(s);
        Map<String, Object> kept = applyOf(applyId);
        assertThat((List<Map<String, Object>>) kept.get("lines")).isEqualTo(before);
        assertThat(code(post("/api/settle/create", applyBody(s, false,
                List.of(line(s.d2(), T2, U2, s.stage(), 5, 4, "4")))))).isEqualTo("STL-0025");
        assertThat(code(post("/api/settle/create", applyBody(s, true,
                List.of(line(s.d1(), T1, U1, s.stage(), 10, 3, "3")))))).isEqualTo("STL-0025");

        for (int i = 0; i < 4; i++) {
            assertThat(code(post("/api/settle/pass", Map.of("id", applyId)))).isEqualTo("OK");
        }
        String bill = post("/api/settle/bill-generate", Map.of("sup", s.sup(), "acct", "ACCT" + s.supId()));
        assertThat(code(bill)).as(bill).isEqualTo("OK");
        assertThat(JsonPath.parse(bill).read("$.data.created[0].amount", String.class)).isEqualTo("53.00");
        String billId = JsonPath.parse(bill).read("$.data.created[0].id", String.class);
        assertDocMatchesSnapshot(billId);
        assertExportMatchesSnapshot(applyId);
        assertPortalMatchesSnapshot(portal, applyId, before);
    }

    private Scenario setup(String label, long supId) {
        seedExtraDict();
        String stage = label + sfx;
        String cs = saveStage(label + "客户" + sfx, List.of(stage));
        String name = label + "项目" + sfx;
        String created = createFlat(name, List.of(cs), List.of(row(cs, T1, U1, null, 10, 100, 2, null,
                List.of(detail(stage, T1, U1, 5, 0), detail(stage, T2, U2, 4, 0),
                        detail(stage, T3, U3, null, 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        String code = read(created, "$.data.id", String.class);
        String cp = read(created, "$.data.pricingRows[0].id", String.class);
        String d1 = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        String d2 = read(created, "$.data.pricingRows[0].stages[0].details[1].id", String.class);
        String d3 = read(created, "$.data.pricingRows[0].stages[0].details[2].id", String.class);
        String sup = "S-" + supId;
        String mounted = mount(code, supId, label + "供应商" + sfx, List.of(
                mountItem(d1, T1, U1, stage, null), mountItem(d2, T2, U2, stage, null),
                mountItem(d3, T3, U3, stage, null)));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
        saveRange(code, sup, stage, d1, 3, "新增参考价", null);
        makeBillable(supId, label + "供应商" + sfx);
        SettlePortalFixture.grantPortal(jdbc, passwordEncoder, supId, label + "对接人" + sfx);
        return new Scenario(code, name, cs, stage, cp, d1, d2, d3, sup, supId);
    }

    private void seedExtraDict() {
        jdbc.update("insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status) values "
                + "('dataType', '视频标注', '视频标注', 3, 0), ('unit', '帧', '帧', 3, 0) on conflict do nothing");
    }

    private String saveRange(String code, String sup, String stage, String comboId, Object ap,
            String reason, Integer idx) {
        Map<String, Object> combo = new LinkedHashMap<>();
        combo.put("type", T1);
        combo.put("unit", U1);
        combo.put("stage", stage);
        combo.put("comboId", comboId);
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("ap", ap);
        range.put("ar", null);
        range.put("from", "2026-12-01");
        range.put("to", "2099-12-31");
        range.put("note", "参考价");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("sup", sup);
        body.put("combo", combo);
        body.put("range", range);
        body.put("reason", reason);
        if (idx != null) {
            body.put("idx", idx);
        }
        String saved = post("/api/project/range-save", body);
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        return saved;
    }

    private void changePricesAndDisable(Scenario s) {
        String upd = post("/api/project/update", updateFlat(s.code(), s.name(), List.of(s.cs()), List.of(
                rowWithId(s.cp(), s.cs(), T1, U1, null, 10, 100, 2, null, List.of(
                        detailWithId(s.d1(), s.stage(), T1, U1, 7, 0, false),
                        detailWithId(s.d2(), s.stage(), T2, U2, 9, 0, false),
                        detailWithId(s.d3(), s.stage(), T3, U3, 8, 0, false)), true)), false));
        assertThat(code(upd)).as(upd).isEqualTo("OK");
        saveRange(s.code(), s.sup(), s.stage(), s.d1(), 9, "供应商调价", 0);
    }

    private String portalSession(Scenario s) {
        String username = "s" + s.supId();
        Long uid = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("insert into sup_contact (id, supplier_id, name, phone, contact_role, is_main, user_id, "
                + "created_at) overriding system value values (?, ?, ?, ?, 1, true, ?, now())",
                s.supId(), s.supId(), "对接人", String.format("138%08d", s.supId()), uid);
        jdbc.update("insert into sys_user_role (user_id, role_id) select u.id, r.id from sys_user u, "
                + "sys_role r where u.username = ? and r.role_key = 'supplier' "
                + "on conflict (user_id, role_id) do nothing", username);
        return loginSession(username, PWD);
    }

    private void makeBillable(long supId, String name) {
        jdbc.update("update sup_supplier set agreement_no = ?, agreement_signed_on = date '2025-01-01' "
                + "where id = ?", "HT-" + supId, supId);
        jdbc.update("insert into sup_bank_account (id, supplier_id, bank_name, branch_no, account_no_enc, "
                + "account_name, is_default, created_at) overriding system value values (?, ?, '工商银行桩分行', "
                + "'0000', ?, ?, true, now())", supId, supId, "ACCT" + supId, name);
    }

    private void assertDocMatchesSnapshot(String billId) throws Exception {
        ResponseEntity<byte[]> resp = rest.exchange("/api/settle/bill-doc?id=" + billId, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), byte[].class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        StringBuilder text = new StringBuilder();
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(resp.getBody()))) {
            for (XWPFTableRow row : doc.getTables().get(0).getRows()) {
                row.getTableCells().forEach(c -> text.append(c.getText()).append('|'));
            }
        }
        assertThat(text.toString()).contains("语音转写").contains("条").contains("|10|3|30.00|")
                .contains("文本情感").contains("张").contains("|5|4|20.00|")
                .contains("视频标注").contains("帧").contains("|2|1.5|3.00|");
    }

    private void assertExportMatchesSnapshot(String applyId) throws Exception {
        ResponseEntity<byte[]> resp = rest.exchange("/api/settle/bill-export", HttpMethod.POST,
                new HttpEntity<>(Map.of(), cookieHeader(cookie)), byte[].class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(resp.getBody()))) {
            Sheet detail = wb.getSheet("明细");
            assertThat(detail.getRow(1).getCell(9).getStringCellValue()).isEqualTo(applyId);
            assertThat(detail.getRow(1).getCell(14).getNumericCellValue()).isEqualTo(53d);
        }
    }

    private void assertPortalMatchesSnapshot(String portal, String applyId,
            List<Map<String, Object>> before) {
        String raw = getAs(portal, "/api/settleApplies");
        List<Map<String, Object>> rows = JsonPath.parse(raw).read("$.data.rows");
        Map<String, Object> row = rows.stream().filter(r -> applyId.equals(r.get("id")))
                .findFirst().orElseThrow();
        List<Map<String, Object>> seen = (List<Map<String, Object>>) row.get("lines");
        assertThat(seen).hasSize(before.size());
        for (int i = 0; i < before.size(); i++) {
            for (String key : SNAPSHOT_KEYS) {
                assertThat(seen.get(i).get(key)).as("line " + i + " " + key)
                        .isEqualTo(before.get(i).get(key));
            }
        }
        assertThat(raw).doesNotContain("customerPrice").doesNotContain("customerAmount")
                .doesNotContain("customerType").doesNotContain("customerQty")
                .doesNotContain("customerPricingId");
        String bills = getAs(portal, "/api/settleBills");
        assertThat(bills).contains("\"amount\":\"53.00\"").doesNotContain("customerPrice");
    }

    private Map<String, Object> applyOf(String code) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/settleApplies"))
                .read("$.data.rows");
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    private String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).as(path).isEqualTo(200);
        return resp.getBody();
    }

    private static Map<String, Object> applyBody(Scenario s, boolean draft,
            List<Map<String, Object>> lines) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", s.code());
        body.put("sup", s.sup());
        body.put("month", "2026-12");
        body.put("payMonth", "2026-12");
        body.put("payer", "镇江嘉创");
        body.put("way", "月末全付");
        body.put("note", "");
        body.put("asDraft", draft);
        body.put("lines", lines);
        return body;
    }

    private static Map<String, Object> line(String comboId, String type, String unit, String stage,
            int qty, double price, String listPrice) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("comboId", comboId);
        line.put("type", type);
        line.put("unit", unit);
        line.put("stage", stage);
        line.put("qty", qty);
        line.put("price", price);
        line.put("amount", "");
        line.put("bonus", 0);
        line.put("note", "");
        line.put("listPrice", listPrice);
        line.put("priceEdited", false);
        line.put("amountEdited", false);
        return line;
    }
}
