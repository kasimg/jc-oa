package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 核对依据变更后重核与过期确认拦截验收 (reconcile ticket 07 / T16):
 * 财务打开确认页后商务更正结算金额 / 变更结算关联, 旧版本确认被拒且提示查看最新内容并重新核对,
 * 业务数据不变且不生成新确认记录; 失去结算关联回到待关联结算/待办; 无原因更正被拒。
 */
@SuppressWarnings("unchecked")
class ReconDiffStaleTest extends ReconDiffTestSupport {

    private static final String CODE16A = "PRJ-RCN-16A";
    private static final String CODE16B = "PRJ-RCN-16B";
    private static final String CODE16C = "PRJ-RCN-16C";

    @Test
    void staleConfirmAfterSettleCorrectionRejectedThenRecheckAndConfirmLatest() {
        reconProject(9102, CODE16A, "过期确认项目", 9101L, BIZ_NICK_ROLE, BIZ_NICK_ROLE);
        Long periodId = savePeriodQty(cookie, CODE16A, "2026-11", "2026-11-01", "2026-11-07", 100);
        String biz = reconRole("rcn_biz16", BIZ_NICK_ROLE, "rcn_biz16_rl", "business", 1,
                BUSINESS_ROLE_POINTS);
        String fin = reconRole("rcn_fin16", FIN_NICK_ROLE, "rcn_fin16_rl", "finance", 1,
                FINANCE_ROLE_POINTS);
        Map<String, Object> inv = launchInvoice(cookie, 9101L, CODE16A, "RCN-T16A", "2026-12-05",
                "99.98", List.of(String.valueOf(periodId)));
        String invId = String.valueOf(inv.get("id"));
        int oldBasis = assertOpenedAndCorrection(invId, periodId, biz, fin);
        assertStaleConfirmedRejected(invId, oldBasis, fin);
        assertRecheckAndConfirmLatest(invId, fin);
        assertNoReasonCorrectionsRejected(invId, periodId, biz, fin);
    }

    private int assertOpenedAndCorrection(String invId, Long periodId, String biz, String fin) {
        Map<String, Object> opened = diffRow(fin, invId);
        assertThat(opened).containsEntry("checkStatus", "待确认").containsEntry("diffAmount", "0.02");
        int oldBasis = ((Number) opened.get("basisVersion")).intValue();
        savePeriodQty(biz, CODE16A, "2026-11", "2026-11-01", "2026-11-07", 100.01, periodId,
                "商务更正结算金额");
        Map<String, Object> latest = diffRow(fin, invId);
        assertThat(latest).containsEntry("diffAmount", "0.03").containsEntry("checkStatus", "待确认")
                .containsEntry("progressStatus", "待处理");
        assertThat(((Number) latest.get("basisVersion")).intValue()).isGreaterThan(oldBasis);
        return oldBasis;
    }

    private void assertStaleConfirmedRejected(String invId, int oldBasis, String fin) {
        int eventsBefore = countRows("select count(*) from recon_invoice_diff_event "
                + "where invoice_id = ?::bigint", invId);
        int snapBefore = confirmSnapCount("RCN-T16A");
        String stale = confirmDiff(fin, invId, oldBasis, "旧版本确认", "接受差异");
        assertThat(code(stale)).isEqualTo("RCN-0003");
        assertThat(message(stale)).contains("查看最新内容").contains("重新核对");
        assertUnchanged(invId, eventsBefore, snapBefore, "0.03");
        assertThat(countRows("select count(*) from recon_invoice_diff where invoice_id = ?::bigint "
                + "and confirmed_by = ''", invId)).isEqualTo(1);
    }

    private void assertRecheckAndConfirmLatest(String invId, String fin) {
        int newBasis = ((Number) diffRow(fin, invId).get("basisVersion")).intValue();
        String rechecked = recheck(fin, invId);
        assertThat(code(rechecked)).as(rechecked).isEqualTo("OK");
        Map<String, Object> fresh = JsonPath.parse(rechecked).read("$.data");
        assertThat((Number) fresh.get("basisVersion")).isEqualTo(newBasis);
        assertThat(fresh).containsEntry("diffAmount", "0.03").containsEntry("checkStatus", "待确认");
        String ok = confirmDiff(fin, invId, newBasis, "按最新依据确认", "接受差异");
        assertThat(code(ok)).as(ok).isEqualTo("OK");
        Map<String, Object> confirmed = JsonPath.parse(ok).read("$.data");
        assertThat(confirmed).containsEntry("checkStatus", "已确认").containsEntry("confirmedDiff", "0.03");
        assertThat((List<Map<String, Object>>) confirmed.get("snapshots")).hasSize(1);
    }

    private void assertNoReasonCorrectionsRejected(String invId, Long periodId, String biz,
            String fin) {
        Map<String, Object> before = diffRow(fin, invId);
        int basisBefore = ((Number) before.get("basisVersion")).intValue();
        assertThat(code(updateInvoice(cookie, Map.of("id", invId, "amount", "99.97")))).isEqualTo("AR-0013");
        assertThat(code(savePeriod(biz, CODE16A, "2026-11", "2026-11-01", "2026-11-07", lineOf(100.02),
                periodId, null, null))).isEqualTo("STL-0054");
        Map<String, Object> after = diffRow(fin, invId);
        assertThat(after).containsEntry("checkStatus", "已确认").containsEntry("diffAmount", "0.03")
                .containsEntry("confirmedDiff", "0.03");
        assertThat(((Number) after.get("basisVersion")).intValue()).isEqualTo(basisBefore);
    }

    private void assertUnchanged(String invId, int eventsBefore, int snapBefore, String diff) {
        Map<String, Object> state = diffRow(cookie, invId);
        assertThat(state).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理")
                .containsEntry("diffAmount", diff).containsEntry("confirmedBy", "")
                .containsEntry("confirmedDiff", "");
        assertThat((List<Object>) state.get("snapshots")).isEmpty();
        assertThat(countRows("select count(*) from recon_invoice_diff_event "
                + "where invoice_id = ?::bigint", invId)).isEqualTo(eventsBefore);
        assertThat(confirmSnapCount("RCN-T16A")).isEqualTo(snapBefore);
    }

    private int confirmSnapCount(String invoiceNo) {
        return countRows("select count(*) from biz_trail_record where doc_type = 'reconcile_diff' "
                + "and doc_code = ? and kind = 'CONFIRM_SNAPSHOT'", invoiceNo);
    }

    @Test
    void linkChangeInvalidatesOldConfirmAndUnlinkReturnsToPendingLink() {
        reconProject(9103, CODE16B, "关联变更项目", 9102L, BIZ_NICK_ROLE, BIZ_NICK_ROLE);
        Long pA = savePeriodQty(cookie, CODE16B, "2026-11", "2026-11-01", "2026-11-07", 100);
        Long pB = savePeriodQty(cookie, CODE16B, "2026-10", "2026-10-08", "2026-10-14", 50);
        String fin = reconRole("rcn_fin16b", FIN_NICK_ROLE, "rcn_fin16b_rl", "finance", 1,
                FINANCE_ROLE_POINTS);
        Map<String, Object> inv = launchInvoice(cookie, 9102L, CODE16B, "RCN-T16B", "2026-12-05",
                "99.99", List.of(String.valueOf(pA)));
        String invId = String.valueOf(inv.get("id"));
        int oldBasis = ((Number) diffRow(fin, invId).get("basisVersion")).intValue();
        assertLinkChangeStale(invId, pB, oldBasis, fin);
        assertUnlinkStates(invId, pA, pB, fin);
    }

    private void assertLinkChangeStale(String invId, Long pB, int oldBasis, String fin) {
        assertThat(linkInvoice(cookie, invId, List.of(String.valueOf(pB)))).contains("\"code\":\"OK\"");
        Map<String, Object> changed = diffRow(fin, invId);
        assertThat(changed).containsEntry("diffAmount", "50.01").containsEntry("checkStatus", "待确认");
        assertThat(((Number) changed.get("basisVersion")).intValue()).isGreaterThan(oldBasis);
        assertThat(code(confirmDiff(fin, invId, oldBasis, "旧依据确认", "接受差异"))).isEqualTo("RCN-0003");
        assertThat((List<Map<String, Object>>) diffRow(fin, invId).get("snapshots")).isEmpty();
    }

    private void assertUnlinkStates(String invId, Long pA, Long pB, String fin) {
        assertThat(code(unlinkInvoice(cookie, invId, List.of("99999")))).isEqualTo("AR-0017");
        assertThat(code(unlinkInvoice(cookie, invId, List.of(String.valueOf(pB)), " ")))
                .isEqualTo("AR-0005");
        assertThat(code(unlinkInvoice(cookie, invId, List.of(String.valueOf(pB)), "误关联结算期")))
                .isEqualTo("OK");
        Map<String, Object> partial = diffRow(fin, invId);
        assertThat(partial).containsEntry("diffAmount", "0.01").containsEntry("linkedAmount", "100.00")
                .containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理");
        int basisPartial = ((Number) partial.get("basisVersion")).intValue();
        assertThat(countRows("select count(*) from biz_trail_record where doc_type = 'sales_invoice' "
                + "and doc_code = 'RCN-T16B' and action = 'UNLINK' and reason like ?",
                "%误关联结算期%")).isEqualTo(1);
        assertThat(countRows("select count(*) from biz_trail_record where doc_type = 'sales_invoice' "
                + "and doc_code = 'RCN-T16B' and action = 'UNLINK' and reason like ?",
                "%" + pB + "%")).isEqualTo(1);
        assertThat(code(unlinkInvoice(cookie, invId, List.of(String.valueOf(pA)), "全部误关联")))
                .isEqualTo("OK");
        Map<String, Object> unlinked = diffRow(fin, invId);
        assertThat(unlinked).containsEntry("checkStatus", "待关联结算").containsEntry("progressStatus", "待办")
                .containsEntry("diffAmount", "").containsEntry("diffSide", "")
                .containsEntry("linkedAmount", "0.00");
        assertThat((List<Object>) unlinked.get("linkedSettleIds")).isEmpty();
        assertThat(((Number) unlinked.get("basisVersion")).intValue()).isGreaterThan(basisPartial);
        assertThat(countRows("select count(*) from fin_invoice_settle_link where invoice_id = ?::bigint "
                + "and deleted = false", invId)).isZero();
        // 解除后的结算期可重新关联到正确发票
        Map<String, Object> inv2 = launchInvoice(cookie, 9102L, CODE16B, "RCN-T16B2", "2026-12-06",
                "100.00", null);
        assertThat(linkInvoice(cookie, String.valueOf(inv2.get("id")),
                List.of(String.valueOf(pA)))).contains("\"code\":\"OK\"");
    }

    @Test
    void businessCannotUnlinkOrConfirmAndRecheckRequiresReconcilePoint() {
        reconProject(9104, CODE16C, "越权项目", 9104L, BIZ_NICK_ROLE, BIZ_NICK_ROLE);
        Long pA = savePeriodQty(cookie, CODE16C, "2026-11", "2026-11-01", "2026-11-07", 100);
        Map<String, Object> inv = launchInvoice(cookie, 9104L, CODE16C, "RCN-T16C", "2026-12-05",
                "99.99", List.of(String.valueOf(pA)));
        String invId = String.valueOf(inv.get("id"));
        String biz = reconRole("rcn_biz16c", BIZ_NICK_ROLE, "rcn_biz16c_rl", "business", 1,
                BUSINESS_ROLE_POINTS);
        String employee = reconRole("rcn_emp16c", "对账员工丙", "rcn_emp16c_rl", "employee", 5, "[]");
        assertForbiddenWrites(biz, employee, invId, pA);
        Map<String, Object> state = diffRow(cookie, invId);
        assertThat(state).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理")
                .containsEntry("explanation", "").containsEntry("confirmedBy", "");
        assertThat(countRows("select count(*) from fin_invoice_settle_link where invoice_id = ?::bigint "
                + "and deleted = false", invId)).isEqualTo(1);
    }

    private void assertForbiddenWrites(String biz, String employee, String invId, Long pA) {
        assertThat(status(biz, UNLINK_URL, Map.of("id", invId, "settleIds", List.of(String.valueOf(pA)))))
                .isEqualTo(403);
        assertThat(status(biz, CONFIRM_URL, Map.of("invoiceId", invId, "basisVersion", 1,
                "reason", "越权确认"))).isEqualTo(403);
        assertThat(status(employee, EXPLAIN_URL, Map.of("invoiceId", invId, "note", "越权说明")))
                .isEqualTo(403);
        assertThat(status(employee, RECHECK_URL, Map.of("invoiceId", invId))).isEqualTo(403);
    }

    private int status(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        return resp.getStatusCode().value();
    }
}
