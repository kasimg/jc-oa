package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailAttachmentInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.dto.TrailSnapshotInput;
import com.jc.oa.common.trail.dto.TrailSourceInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import com.jc.oa.common.web.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 统一业务留痕写侧验收 (ticket 02): 四类记录落库、业务发生日/操作时间分开、关键更正无原因拦截
 * (业务数据与留痕均不变)、备注改动留前后值、同事务原子提交。
 */
class BizTrailWriteTest extends BizTrailTestSupport {

    private static final String PRJ = "PRJ-TRAIL-01";
    private static final String PRJ_NAME = "留痕项目一";
    private static final LocalDate OCCURRED = LocalDate.of(2026, 11, 1);

    @Test
    @DisplayName("四类记录落库: 原始凭证及识别结果/字段变更/状态流转/对账确认快照, 业务日与操作时间分开")
    void recordsFourKindsWithDatesActorAndValues() {
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 24, 10, 30, 15));
        var doc = customerDoc(9102, "CS-2026-11", PRJ, PRJ_NAME);
        seedFourKinds(doc);
        List<Map<String, Object>> rows = trailRows();
        assertThat(rows).hasSize(4);
        assertThat(rows).extracting(r -> r.get("kind"))
                .containsExactly("SOURCE_DOC", "FIELD_CHANGE", "STATUS_CHANGE", "CONFIRM_SNAPSHOT");
        assertSourceRow(rows.get(0));
        assertChangesRow(rows.get(1));
        assertStatusRow(rows.get(2));
        assertSnapshotRow(rows.get(3));
    }

    private void seedFourKinds(TrailDocumentInput doc) {
        trailWrite.recordSource(new TrailSourceInput(doc, OCCURRED, "OCR_SAVE",
                TrailActorInput.user(7L, "张三"), "补录凭证",
                List.of(new TrailAttachmentInput("att1", "发票.jpg", 2048L, "image/jpeg",
                        "ar/2026/11/inv.jpg")),
                Map.of("amount", "120.00", "date", "2026-11-01"),
                Map.of("amount", "100.00", "date", "2026-11-01")));
        trailWrite.recordFieldChange(new TrailChangesInput(doc, OCCURRED, "CORRECT",
                TrailActorInput.user(7L, "张三"), "金额更正",
                List.of(new TrailFieldChangeInput("amount", "金额", "100.00", "120.00"),
                        new TrailFieldChangeInput("remark", "备注", "旧备注", "新备注"))));
        trailWrite.recordStatusChange(new TrailStatusInput(doc, OCCURRED, "SUBMIT",
                TrailActorInput.system("定时任务"), "提交审批", "草稿", "待商务审批"));
        var invDoc = new TrailDocumentInput("sales_invoice", 9201L,
                "INV-001", 3, PRJ, PRJ_NAME, SUP_CODE, "留痕供应商");
        trailWrite.recordConfirmSnapshot(new TrailSnapshotInput(invDoc, OCCURRED, "CONFIRM",
                TrailActorInput.user(9L, "财务王五"), "接受差异",
                new TrailSnapshotInput.Snapshot(
                        List.of(new TrailSnapshotInput.DocRef("sales_invoice", 9201L, "INV-001", 3)),
                        List.of("CS-2026-11"), Map.of("formula", "结算-开票"),
                        "R1", List.of(new TrailSnapshotInput.Amount("票面价税合计", "amount", "99980.00")),
                        "20.00", "接受差异", "财务王五", "2026-12-24 10:30:15")));
    }

    private static void assertSourceRow(Map<String, Object> source) {
        assertThat(source).containsEntry("occurred_on", "2026-11-01")
                .containsEntry("operated_at", "2026-12-24 10:30:15")
                .containsEntry("action", "OCR_SAVE").containsEntry("source", "USER")
                .containsEntry("actor_name", "张三").containsEntry("doc_type", "customer_settlement")
                .containsEntry("doc_code", "CS-2026-11").containsEntry("doc_version", 1)
                .containsEntry("project_code", PRJ).containsEntry("visibility", "INTERNAL");
        var payload = JsonPath.parse(String.valueOf(source.get("payload")));
        assertThat(payload.read("$.attachments[0].name", String.class)).isEqualTo("发票.jpg");
        assertThat(payload.read("$.ocrRaw.amount", String.class)).isEqualTo("120.00");
        assertThat(payload.read("$.confirmed.amount", String.class)).isEqualTo("100.00");
        assertThat(payload.read("$.diff.amount.before", String.class)).isEqualTo("120.00");
    }

    private static void assertChangesRow(Map<String, Object> changes) {
        var payload = JsonPath.parse(String.valueOf(changes.get("payload")));
        assertThat(payload.read("$.changes[0].field", String.class)).isEqualTo("amount");
        assertThat(payload.read("$.changes[0].before", String.class)).isEqualTo("100.00");
        assertThat(payload.read("$.changes[0].after", String.class)).isEqualTo("120.00");
        assertThat(payload.read("$.changes[0].sensitivity", String.class)).isEqualTo("AMOUNT");
        assertThat(payload.read("$.changes[1].field", String.class)).isEqualTo("remark");
    }

    private static void assertStatusRow(Map<String, Object> status) {
        assertThat(status).containsEntry("source", "SYSTEM").containsEntry("actor_name", "定时任务");
        var payload = JsonPath.parse(String.valueOf(status.get("payload")));
        assertThat(payload.read("$.fromStatus", String.class)).isEqualTo("草稿");
        assertThat(payload.read("$.toStatus", String.class)).isEqualTo("待商务审批");
    }

    private static void assertSnapshotRow(Map<String, Object> snap) {
        var payload = JsonPath.parse(String.valueOf(snap.get("payload")));
        assertThat(payload.read("$.snapshot.ruleVersion", String.class)).isEqualTo("R1");
        assertThat(payload.read("$.snapshot.amounts[0].value", String.class)).isEqualTo("99980.00");
        assertThat(payload.read("$.snapshot.diff", String.class)).isEqualTo("20.00");
        assertThat(payload.read("$.snapshot.conclusion", String.class)).isEqualTo("接受差异");
        assertThat(payload.read("$.snapshot.confirmedBy", String.class)).isEqualTo("财务王五");
    }

    @Test
    @DisplayName("关键更正 (金额/时间归属/项目归属) 无原因被拒且不落库; 空白原因同拒; 备注修改免原因留前后值")
    void sensitiveCorrectionsWithoutReasonRejectedAndRemarkAllowed() {
        var doc = customerDoc(9102, "CS-REASON", PRJ, PRJ_NAME);
        for (TrailFieldChangeInput change : List.of(
                new TrailFieldChangeInput("amount", "金额", "100.00", "120.00"),
                new TrailFieldChangeInput("attribution_month", "归属月", "2026-11", "2026-12"),
                new TrailFieldChangeInput("projectId", "所属项目", "1", "2"),
                new TrailFieldChangeInput("received_on", "到账日", "2026-11-01", "2026-11-02"))) {
            assertThatThrownBy(() -> trailWrite.recordFieldChange(new TrailChangesInput(doc, OCCURRED,
                    "CORRECT", TrailActorInput.user(7L, "张三"), "", List.of(change))))
                    .isInstanceOf(BizException.class)
                    .extracting(e -> ((BizException) e).getErrorCode().code())
                    .isEqualTo("TRL-0001");
        }
        assertThatThrownBy(() -> trailWrite.recordFieldChange(new TrailChangesInput(doc, OCCURRED,
                "CORRECT", TrailActorInput.user(7L, "张三"), "   ",
                List.of(new TrailFieldChangeInput("amount", "金额", "100.00", "120.00")))))
                .isInstanceOf(BizException.class);
        assertThat(trailCount()).isZero();

        trailWrite.recordFieldChange(new TrailChangesInput(doc, OCCURRED, "UPDATE",
                TrailActorInput.user(7L, "张三"), "",
                List.of(new TrailFieldChangeInput("remark", "备注", "旧", "新"))));
        trailWrite.recordFieldChange(new TrailChangesInput(doc, OCCURRED, "UPDATE",
                TrailActorInput.user(7L, "张三"), "",
                List.of(new TrailFieldChangeInput("amount", "金额", "100.00", "100.00"))));
        List<Map<String, Object>> rows = trailRows();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("reason")).isEqualTo("");
        var remarkPayload = JsonPath.parse(String.valueOf(rows.get(0).get("payload")));
        assertThat(remarkPayload.read("$.changes[0].field", String.class)).isEqualTo("remark");
        assertThat(remarkPayload.read("$.changes[0].before", String.class)).isEqualTo("旧");
        assertThat(remarkPayload.read("$.changes[0].after", String.class)).isEqualTo("新");
        assertThat(JsonPath.parse(String.valueOf(rows.get(1).get("payload")))
                .read("$.changes[0].field", String.class)).isEqualTo("amount");
    }

    @Test
    @DisplayName("同事务原子: 无原因拦截时业务改动回滚且无留痕; 成功时业务改动与留痕同批提交")
    void rejectedCorrectionRollsBackBusinessChangeAndWritesNoTrail() {
        insertProject(9102, PRJ, "原项目名", PM_NICK);
        var doc = customerDoc(9102, "CS-ATOMIC", PRJ, "原项目名");
        TransactionTemplate tx = new TransactionTemplate(txManager);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            jdbc.update("update prj_project set name = ? where id = ?", "不应保留", 9102L);
            trailWrite.recordFieldChange(new TrailChangesInput(doc, OCCURRED, "CORRECT",
                    TrailActorInput.user(7L, "张三"), "",
                    List.of(new TrailFieldChangeInput("amount", "金额", "100", "120"))));
        })).isInstanceOf(BizException.class);
        assertThat(jdbc.queryForObject("select name from prj_project where id = 9102", String.class))
                .isEqualTo("原项目名");
        assertThat(trailCount()).isZero();

        tx.executeWithoutResult(status -> {
            jdbc.update("update prj_project set name = ? where id = ?", "改名成功", 9102L);
            trailWrite.recordFieldChange(new TrailChangesInput(doc, OCCURRED, "CORRECT",
                    TrailActorInput.user(7L, "张三"), "业务更正",
                    List.of(new TrailFieldChangeInput("amount", "金额", "100", "120"))));
        });
        assertThat(jdbc.queryForObject("select name from prj_project where id = 9102", String.class))
                .isEqualTo("改名成功");
        assertThat(trailCount()).isEqualTo(1);
    }
}
