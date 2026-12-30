package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 入链闸·草稿提交与修改重提集成测试: 三处入口同过门户账号/金额/明细/月份;
 * 草稿提交按库内明细重过数量与计价组合; 修改重提带修改行取本轮重算值。
 */
class SettleEntryGateFlowTest extends SettleChainSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "入链供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-HD", "入链项目");
        insertSupItem(9101, 9101, "语音转写", "条", "");
    }

    @Test
    void draftSubmitChecksPortalAccountAmountAndStoredLines() {
        revokePortalAccount(9101, false);
        String noAccount = createDraft(List.of(line("语音转写", 10, 10)));
        assertThat(code(post("/api/settle/draft-submit", Map.of("id", noAccount)))).isEqualTo("STL-0043");
        assertThat(statusOf(noAccount)).isZero();
        grantPortalAccount(9101, "入链供应商");
        assertThat(code(post("/api/settle/draft-submit", Map.of("id", noAccount)))).isEqualTo("OK");
        assertThat(statusOf(noAccount)).isEqualTo(1);

        String zero = createDraft(List.of(line("语音转写", 1, 100, -100)));
        String zeroOut = post("/api/settle/draft-submit", Map.of("id", zero));
        assertThat(code(zeroOut)).isEqualTo("STL-0044");
        assertThat(statusOf(zero)).isZero();
        String zeroLine = createDraft(List.of(line("语音转写", 10, 10)));
        jdbc.update("update settle_apply_line set qty = 0, amount = 0 where apply_id = ?", idOf(zeroLine));
        assertThat(code(post("/api/settle/draft-submit", Map.of("id", zeroLine)))).isEqualTo("STL-0024");
        assertThat(statusOf(zeroLine)).isZero();
        String gone = createDraft(List.of(line("语音转写", 10, 10)));
        String badMonth = createDraft(List.of(line("语音转写", 10, 10)));
        jdbc.update("update settle_apply set pay_month = '2026/10' where id = ?", idOf(badMonth));
        assertThat(code(post("/api/settle/draft-submit", Map.of("id", badMonth)))).isEqualTo("STL-0005");
        assertThat(statusOf(badMonth)).isZero();
        jdbc.update("delete from prj_pricing where project_id = 9101 and supplier_id = 9101");
        assertThat(code(post("/api/settle/draft-submit", Map.of("id", gone)))).isEqualTo("STL-0025");
        assertThat(statusOf(gone)).isZero();
    }

    @Test
    void draftSubmitRejectsDisabledAccountAndNegativeTotal() {
        String disabled = createDraft(List.of(line("语音转写", 10, 10)));
        revokePortalAccount(9101, true);
        assertThat(code(post("/api/settle/draft-submit", Map.of("id", disabled)))).isEqualTo("STL-0043");
        assertThat(statusOf(disabled)).isZero();
        grantPortalAccount(9101, "入链供应商");
        String negative = createDraft(List.of(line("语音转写", 1, 100, -150)));
        assertThat(code(post("/api/settle/draft-submit", Map.of("id", negative)))).isEqualTo("STL-0044");
        assertThat(statusOf(negative)).isZero();
    }

    @Test
    void resubmitNoEditRejectsDisabledAccountAndNegativeTotal() {
        long disabled = statusReturned(9311, "SA-2612-E31", "400");
        insertLine(disabled, "语音转写", "条", "10", "40", "400", "0");
        revokePortalAccount(9101, true);
        assertThat(code(post("/api/settle/resubmit", Map.of("id", "SA-2612-E31")))).isEqualTo("STL-0043");
        assertThat(jdbc.queryForObject("select status from settle_apply where id = 9311", Integer.class))
                .isEqualTo(6);
        grantPortalAccount(9101, "入链供应商");
        long negative = statusReturned(9312, "SA-2612-E32", "-50");
        insertLine(negative, "语音转写", "条", "10", "40", "400", "0");
        assertThat(code(post("/api/settle/resubmit", Map.of("id", "SA-2612-E32")))).isEqualTo("STL-0044");
        assertThat(jdbc.queryForObject("select status from settle_apply where id = 9312", Integer.class))
                .isEqualTo(6);
    }

    @Test
    void resubmitNoEditChecksAllGatesFromStoredRow() {
        long noAccount = statusReturned(9301, "SA-2612-E01", "400");
        insertLine(noAccount, "语音转写", "条", "10", "40", "400", "0");
        revokePortalAccount(9101, false);
        assertThat(code(post("/api/settle/resubmit", Map.of("id", "SA-2612-E01")))).isEqualTo("STL-0043");
        grantPortalAccount(9101, "入链供应商");

        long zeroAmt = statusReturned(9302, "SA-2612-E02", "0");
        insertLine(zeroAmt, "语音转写", "条", "10", "40", "400", "0");
        String zeroOut = post("/api/settle/resubmit", Map.of("id", "SA-2612-E02"));
        assertThat(code(zeroOut)).isEqualTo("STL-0044");
        assertThat(message(zeroOut)).isEqualTo("金额合计必须大于 0 —— 扣罚大于结算金额时请线下冲抵或并入下期");

        long zeroLine = statusReturned(9303, "SA-2612-E03", "400");
        insertLine(zeroLine, "语音转写", "条", "0", "40", "0", "0");
        assertThat(code(post("/api/settle/resubmit", Map.of("id", "SA-2612-E03")))).isEqualTo("STL-0024");

        long badMonth = statusReturned(9304, "SA-2612-E04", "400");
        insertLine(badMonth, "语音转写", "条", "10", "40", "400", "0");
        jdbc.update("update settle_apply set period = '2026-9' where id = 9304");
        assertThat(code(post("/api/settle/resubmit", Map.of("id", "SA-2612-E04")))).isEqualTo("STL-0005");

        long gone = statusReturned(9305, "SA-2612-E05", "400");
        insertLine(gone, "语音转写", "条", "10", "40", "400", "0");
        jdbc.update("delete from prj_pricing where project_id = 9101 and supplier_id = 9101");
        assertThat(code(post("/api/settle/resubmit", Map.of("id", "SA-2612-E05")))).isEqualTo("STL-0025");
        assertThat(jdbc.queryForObject("select status from settle_apply where id = 9301", Integer.class))
                .isEqualTo(6);
    }

    @Test
    void resubmitWithEditUsesNewTotalMonthAndComboChecks() {
        long id = statusReturned(9301, "SA-2612-E11", "400");
        insertLine(id, "语音转写", "条", "10", "40", "400", "0");
        String zero = post("/api/settle/resubmit", editBody("SA-2612-E11", "2026-11", "2026-12",
                List.of(line("语音转写", 1, 100, -100))));
        assertThat(code(zero)).isEqualTo("STL-0044");
        String badMonth = post("/api/settle/resubmit", editBody("SA-2612-E11", "2026-9", "2026-12",
                List.of(line("语音转写", 10, 10))));
        assertThat(code(badMonth)).isEqualTo("STL-0005");
        String badCombo = post("/api/settle/resubmit", editBody("SA-2612-E11", "2026-11", "2026-12",
                List.of(line("未配置类型", 10, 10))));
        assertThat(code(badCombo)).isEqualTo("STL-0025");
        String zeroLine = post("/api/settle/resubmit", editBody("SA-2612-E11", "2026-11", "2026-12",
                List.of(line("语音转写", 0, 10))));
        assertThat(code(zeroLine)).isEqualTo("STL-0024");
        revokePortalAccount(9101, false);
        String noAccount = post("/api/settle/resubmit", editBody("SA-2612-E11", "2026-11", "2026-12",
                List.of(line("语音转写", 10, 10))));
        assertThat(code(noAccount)).isEqualTo("STL-0043");
        grantPortalAccount(9101, "入链供应商");
        String ok = post("/api/settle/resubmit", editBody("SA-2612-E11", "2026-11", "2026-12",
                List.of(line("语音转写", 7, 30))));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(applyRow("SA-2612-E11")).containsEntry("state", "待商务审批")
                .containsEntry("month", "2026-11").containsEntry("payMonth", "2026-12");
    }

    private String createDraft(List<Map<String, Object>> lines) {
        String out = post("/api/settle/create", applyBody("S-9101", true, lines));
        assertThat(code(out)).isEqualTo("OK");
        return JsonPath.parse(out).read("$.data.id", String.class);
    }

    private long statusReturned(long id, String code, String amount) {
        insertApply(id, code, 9101, "入链供应商", 9101, "2026-11", 6, 2, "镇江嘉创", 3, amount);
        return id;
    }

    private long idOf(String code) {
        Long id = jdbc.queryForObject("select id from settle_apply where code = ?", Long.class, code);
        return id == null ? -1 : id;
    }

    private int statusOf(String code) {
        Integer status = jdbc.queryForObject("select status from settle_apply where code = ?", Integer.class, code);
        return status == null ? -1 : status;
    }

    private Map<String, Object> editBody(String code, String month, String payMonth,
            List<Map<String, Object>> lines) {
        return Map.of("id", code, "month", month, "payMonth", payMonth, "payer", "镇江嘉创",
                "way", "月末全付", "note", "", "lines", lines);
    }
}
