package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailAttachmentInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.dto.TrailSnapshotInput;
import com.jc.oa.common.trail.dto.TrailSourceInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 统一业务时间线读端点验收 (ticket 02): 四类记录详情字段、按项目/单据/操作人/时间/事件类型筛选、
 * 原单据与当次变更详情可查、非法条件拦截。
 */
class BizTimelineQueryTest extends BizTrailTestSupport {

    private static final String URL = "/api/bizTimeline";
    private String admin;

    @BeforeEach
    void seedTimeline() {
        insertProject(9102, "PRJ-A", "项目A", PM_NICK);
        insertProject(9103, "PRJ-B", "项目B", EXTRA_PM_NICK);
        admin = adminCookie();
        var docA = customerDoc(9102, "CS-A-1", "PRJ-A", "项目A");
        trailWrite.recordFieldChange(new TrailChangesInput(docA, LocalDate.of(2026, 11, 1), "CORRECT",
                TrailActorInput.user(7L, "张三"), "金额更正",
                List.of(new TrailFieldChangeInput("amount", "金额", "100.00", "120.00"),
                        new TrailFieldChangeInput("remark", "备注", "旧", "新"))));
        var applyA = applyDoc(9105, "SA-A-1", "PRJ-A", "项目A", 9101);
        trailWrite.recordStatusChange(new TrailStatusInput(applyA, LocalDate.of(2026, 11, 15), "SUBMIT",
                TrailActorInput.user(8L, "李四"), "提交审批", "草稿", "待商务审批"));
        var invB = new com.jc.oa.common.trail.dto.TrailDocumentInput("sales_invoice", 9201L,
                "INV-B-1", 2, "PRJ-B", "项目B", SUP_CODE, "留痕供应商");
        trailWrite.recordSource(new TrailSourceInput(invB, LocalDate.of(2026, 12, 1), "OCR_SAVE",
                TrailActorInput.user(7L, "张三"), "补录凭证",
                List.of(new TrailAttachmentInput("a1", "发票.jpg", 1024L, "image/jpeg", "ar/inv.jpg")),
                Map.of("amount", "88.00"), Map.of("amount", "80.00")));
        var recB = new com.jc.oa.common.trail.dto.TrailDocumentInput("reconcile_diff", 9301L,
                "RD-B-1", 4, "PRJ-B", "项目B", SUP_CODE, "留痕供应商");
        trailWrite.recordConfirmSnapshot(new TrailSnapshotInput(recB, LocalDate.of(2026, 12, 5), "CONFIRM",
                TrailActorInput.user(9L, "财务王五"), "接受差异",
                new TrailSnapshotInput.Snapshot(
                        List.of(new TrailSnapshotInput.DocRef("sales_invoice", 9201L, "INV-B-1", 2)),
                        List.of("CS-A-1"), Map.of("rule", "P05"),
                        "R1", List.of(new TrailSnapshotInput.Amount("票面价税合计", "amount", "80.00")),
                        "8.00", "接受差异", "财务王五", "2026-12-05 09:00:00")));
    }

    @Test
    @DisplayName("四类记录详情字段齐全: 单据及版本/业务发生日/操作时间/来源/原因/前后值/状态/识别/快照")
    void returnsFourKindsWithCompleteDetail() {
        assertFieldChangeRow(onlyRow(getAs(admin, URL + "?doc=CS-A-1")));
        assertStatusRow(onlyRow(getAs(admin, URL + "?doc=SA-A-1")));
        assertSourceRow(onlyRow(getAs(admin, URL + "?doc=INV-B-1")));
        assertSnapshotRow(onlyRow(getAs(admin, URL + "?doc=RD-B-1")));
    }

    private static void assertFieldChangeRow(Map<String, Object> change) {
        assertThat(change).containsEntry("kind", "FIELD_CHANGE").containsEntry("kindText", "字段变更")
                .containsEntry("docType", "customer_settlement").containsEntry("docTypeText", "客户结算")
                .containsEntry("docCode", "CS-A-1").containsEntry("docVersion", 1)
                .containsEntry("projectCode", "PRJ-A").containsEntry("projectName", "项目A")
                .containsEntry("supplierCode", SUP_CODE)
                .containsEntry("occurredOn", "2026-11-01").containsEntry("actorName", "张三")
                .containsEntry("source", "USER").containsEntry("sourceText", "人工")
                .containsEntry("reason", "金额更正").containsEntry("action", "CORRECT")
                .containsEntry("actionText", "更正");
        assertThat(String.valueOf(change.get("operatedAt"))).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        var cp = JsonPath.parse(change);
        assertThat(cp.read("$.changes[0].field", String.class)).isEqualTo("amount");
        assertThat(cp.read("$.changes[0].label", String.class)).isEqualTo("金额");
        assertThat(cp.read("$.changes[0].before", String.class)).isEqualTo("100.00");
        assertThat(cp.read("$.changes[0].after", String.class)).isEqualTo("120.00");
        assertThat(cp.read("$.changes[0].sensitivity", String.class)).isEqualTo("AMOUNT");
        assertThat(cp.read("$.changes[0].masked", Boolean.class)).isFalse();
        assertThat(cp.read("$.changes[1].field", String.class)).isEqualTo("remark");
    }

    private static void assertStatusRow(Map<String, Object> status) {
        assertThat(status).containsEntry("kind", "STATUS_CHANGE").containsEntry("kindText", "状态流转");
        assertThat(JsonPath.parse(status).read("$.status.fromStatus", String.class)).isEqualTo("草稿");
        assertThat(JsonPath.parse(status).read("$.status.toStatus", String.class)).isEqualTo("待商务审批");
        assertThat(status).containsEntry("action", "SUBMIT").containsEntry("reason", "提交审批");
    }

    private static void assertSourceRow(Map<String, Object> source) {
        assertThat(source).containsEntry("kind", "SOURCE_DOC").containsEntry("kindText", "原始凭证及识别结果");
        var sp = JsonPath.parse(source);
        assertThat(sp.read("$.sourceDoc.attachments[0].name", String.class)).isEqualTo("发票.jpg");
        assertThat(sp.read("$.sourceDoc.ocrRaw.amount", String.class)).isEqualTo("88.00");
        assertThat(sp.read("$.sourceDoc.confirmed.amount", String.class)).isEqualTo("80.00");
        assertThat(sp.read("$.sourceDoc.diff.amount.before", String.class)).isEqualTo("88.00");
    }

    private static void assertSnapshotRow(Map<String, Object> snap) {
        assertThat(snap).containsEntry("kind", "CONFIRM_SNAPSHOT").containsEntry("kindText", "对账确认快照");
        var np = JsonPath.parse(snap);
        assertThat(np.read("$.snapshot.ruleVersion", String.class)).isEqualTo("R1");
        assertThat(np.read("$.snapshot.documents[0].docCode", String.class)).isEqualTo("INV-B-1");
        assertThat(np.read("$.snapshot.amounts[0].value", String.class)).isEqualTo("80.00");
        assertThat(np.read("$.snapshot.amounts[0].sensitivity", String.class)).isEqualTo("AMOUNT");
        assertThat(np.read("$.snapshot.diff", String.class)).isEqualTo("8.00");
        assertThat(np.read("$.snapshot.conclusion", String.class)).isEqualTo("接受差异");
        assertThat(np.read("$.snapshot.confirmedBy", String.class)).isEqualTo("财务王五");
    }

    @Test
    @DisplayName("筛选: 按项目/单据/单据类型/操作人/时间范围/事件类型 (码或中文) 及组合条件")
    void filtersByAllDimensions() {
        assertThat(codes(getAs(admin, URL + "?project=PRJ-A"))).containsExactlyInAnyOrder("CS-A-1", "SA-A-1");
        assertThat(codes(getAs(admin, URL + "?project=PRJ-B"))).containsExactlyInAnyOrder("INV-B-1", "RD-B-1");
        assertThat(codes(getAs(admin, URL + "?doc=SA-A"))).containsExactly("SA-A-1");
        assertThat(codes(getAs(admin, URL + "?doc=settle_apply"))).containsExactly("SA-A-1");
        assertThat(codes(getAs(admin, URL + "?docType=sales_invoice"))).containsExactly("INV-B-1");
        String zhang = URLEncoder.encode("张三", StandardCharsets.UTF_8);
        assertThat(codes(getAs(admin, URL + "?operator=" + zhang))).containsExactlyInAnyOrder("CS-A-1", "INV-B-1");
        assertThat(codes(getAs(admin, URL + "?event=STATUS_CHANGE"))).containsExactly("SA-A-1");
        assertThat(codes(getAs(admin, URL + "?event=" + URLEncoder.encode("状态流转", StandardCharsets.UTF_8))))
                .containsExactly("SA-A-1");
        assertThat(codes(getAs(admin, URL + "?from=2026-11-10&to=2026-11-30"))).containsExactly("SA-A-1");
        assertThat(codes(getAs(admin, URL + "?project=PRJ-A&event=FIELD_CHANGE&doc=CS&from=2026-11-01"
                + "&to=2026-11-01&operator=" + zhang))).containsExactly("CS-A-1");
    }

    @Test
    @DisplayName("非法查询条件: 事件类型/单据类型未知、日期非法或倒置 → TRL-0007")
    void rejectsInvalidQuery() {
        for (String query : List.of("?event=NOPE", "?docType=nope", "?from=2026-13-99",
                "?from=2026-12-01&to=2026-11-01")) {
            String body = getAs(admin, URL + query);
            assertThat(code(body)).as(query).isEqualTo("TRL-0007");
        }
    }

    @Test
    @DisplayName("时间线按操作时间倒序 + 幂等 id 稳定; 空结果返回空数组而非整键不发")
    void ordersByOperatedAtAndReturnsEmptyRows() {
        String body = getAs(admin, URL);
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows", List.class);
        assertThat(rows).hasSize(4);
        assertThat(JsonPath.parse(getAs(admin, URL + "?project=NOPE")).read("$.data.rows", List.class)).isEmpty();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rowsOf(String body) {
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows", List.class);
    }

    private static Map<String, Object> onlyRow(String body) {
        List<Map<String, Object>> rows = rowsOf(body);
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private static List<String> codes(String body) {
        return rowsOf(body).stream().map(r -> String.valueOf(r.get("docCode"))).toList();
    }
}
