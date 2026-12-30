package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 跨月报销计入其他应付、项目应付、双侧结算差额与项目结余的验收 (ticket 02):
 * 11 月应收 100 万 / 供应商应付 60 万 / 11 月差旅 5 万、12 月终审、次年 1 月实付。
 * 审批中与驳回不计; 终审后按归属月计一次 (无论是否付款); 1 月付款只落实际付款日,
 * 不改归属月成本、不追加项目应付; 财务改归属月后原月与新月各自更新。
 */
@SuppressWarnings("unchecked")
class ReimOtherPayableLedgerTest extends ReimAttributionTestSupport {

    private static final String PROJECT = "PRJ-REIM";
    private static final String NAME = "报销归属项目";

    @BeforeEach
    void seedLedgerBase() {
        insertSup(9101, "台账供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProject(9111, PROJECT, NAME, BIZ_NICK);
        assertOk(savePeriod(cookie, PROJECT, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(1000000)));
        insertApply(9301, "SA-2611-REIM", 9101, "台账供应商甲", 9111, "2026-11", 5, 1,
                "镇江嘉创", 3, "600000");
        insertLine(9301, "语音转写", "条", "1", "600000", "600000", "0");
    }

    @Test
    void crossMonthReimCountsOnceAtAttributionMonthAndPaymentIsCashOnly() {
        long rejected = applyReim(PROJECT, NAME, "2026-11-08", null, "30000");
        rejectAtFirst(rejected);
        assertThat(reimRow(rejected)).containsEntry("state", "已驳回");
        assertNov(0);
        long form = applyReim(PROJECT, NAME, "2026-11-12", null, "50000");
        assertThat(reimRow(form)).containsEntry("state", "待财务审批")
                .containsEntry("attributionMonth", "2026-11");
        approveOnce(form);
        assertThat(reimRow(form)).containsEntry("state", "待财务审批");
        assertNov(0);
        approveInDecember(form);
        assertThat(reimRow(form)).containsEntry("state", "待付款").containsEntry("payAt", "");
        assertNov(50000);
        assertThat(ledgerRows(cookie, "?month=2026-12&project=" + PROJECT)).isEmpty();
        assertSummaries(50000);
        String code = String.valueOf(reimRow(form).get("id"));
        payInJanuary(code);
        Map<String, Object> paid = reimRow(form);
        assertThat(paid).containsEntry("state", "已付款").containsEntry("payAt", "2027-01-10")
                .containsEntry("attributionMonth", "2026-11").containsEntry("occurredOn", "2026-11-12");
        assertNov(50000);
        assertThat(ledgerRows(cookie, "?month=2027-01&project=" + PROJECT)).isEmpty();
        assertSummaries(50000);
        moveToDecember(code);
    }

    private void approveInDecember(long form) {
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 18, 10, 0));
        try {
            approveToEnd(form);
        } finally {
            OaTime.pinForTest(null);
        }
    }

    private void payInJanuary(String code) {
        OaTime.pinForTest(LocalDateTime.of(2027, 1, 10, 10, 0));
        try {
            String resp = post(MARK_PAID_PATH, Map.of("ids", List.of(code)));
            assertOk(resp);
            assertThat(dataValue(resp, "updated")).isEqualTo("1");
        } finally {
            OaTime.pinForTest(null);
        }
    }

    /** 11 月台账: 应收 100 万 / 供应商应付 60 万, 其他应付随参数变; 两侧差额恒 40 万, 结余扣其他应付 */
    private void assertNov(int other) {
        String otherText = BigDecimal.valueOf(other).setScale(2).toPlainString();
        String payableText = BigDecimal.valueOf(600000L + other).setScale(2).toPlainString();
        String balanceText = BigDecimal.valueOf(400000L - other).setScale(2).toPlainString();
        Map<String, Object> nov = ledgerRow(cookie, "?month=2026-11", PROJECT, "2026-11");
        assertThat(nov).containsEntry("projectReceivable", "1000000.00")
                .containsEntry("supplierPayable", "600000.00")
                .containsEntry("otherPayable", otherText).containsEntry("projectPayable", payableText)
                .containsEntry("dualDiff", "400000.00").containsEntry("projectBalance", balanceText);
    }

    private void assertSummaries(int other) {
        String otherText = BigDecimal.valueOf(other).setScale(2).toPlainString();
        String payableText = BigDecimal.valueOf(600000L + other).setScale(2).toPlainString();
        String balanceText = BigDecimal.valueOf(400000L - other).setScale(2).toPlainString();
        Map<String, Object> biz = rowsOf(getAs(cookie,
                "/api/settleBizSummary?project=" + PROJECT + "&month=2026-11"));
        assertThat(biz).containsEntry("receivable", "1000000.00")
                .containsEntry("supplierPayable", "600000.00")
                .containsEntry("otherPayable", otherText).containsEntry("payable", payableText)
                .containsEntry("dualDiff", "400000.00").containsEntry("balance", balanceText);
        Map<String, Object> pm = rowsOf(getAs(cookie,
                "/api/settleProjectSummary?project=" + PROJECT + "&month=2026-11"));
        assertThat(pm).containsEntry("supplierPayable", "600000.00")
                .containsEntry("otherPayable", otherText).containsEntry("payable", payableText);
    }

    private void moveToDecember(String code) {
        String fin = baseSession("attr_fin_ledger", "归属月财务", "finance",
                "[\"act:reim.finance\"]", 1);
        assertOk(postAs(fin, PERIOD_PATH, Map.of("id", code, "attributionMonth", "2026-12")));
        assertNov(0);
        Map<String, Object> dec = ledgerRow(cookie, "?month=2026-12&project=" + PROJECT,
                PROJECT, "2026-12");
        assertThat(dec).containsEntry("otherPayable", "50000.00")
                .containsEntry("projectPayable", "50000.00").containsEntry("supplierPayable", "0.00")
                .containsEntry("dualDiff", null).containsEntry("projectBalance", null);
        Map<String, Object> decBiz = rowsOf(getAs(cookie,
                "/api/settleBizSummary?project=" + PROJECT + "&month=2026-12"));
        assertThat(decBiz).containsEntry("otherPayable", "50000.00")
                .containsEntry("payable", "50000.00").containsEntry("receivable", null)
                .containsEntry("dualDiff", null).containsEntry("balance", null);
    }
}
