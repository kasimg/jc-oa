package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算授权财务验收 (operating-accounts ticket 01):
 * 项目商务负责人 / 获该项目显式授权的财务 / admin 可录入更正并指定归属月;
 * 仅财务基线未获项目授权、PM/员工越权写入均 STL-0041 且既有记录金额不变。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety") class SettleCustomerFinanceAuthTest extends SettleCustomerFinanceTestSupport {

    private static final String CODE = "PRJ-OA-T01-AUTH";
    private static final String NAME = "授权财务项目";
    private static final String CODE_B = "PRJ-OA-T01-AUTHB";
    private static final String GRANTED_USER = "oa_t01_fin_granted";
    private static final String PLAIN_USER = "oa_t01_fin_plain";

    @Test
    void financeNeedsExplicitProjectGrantAndUnauthorizedRolesChangeNothing() {
        oneLineProject(9102, CODE, NAME);
        oneLineProject(9103, CODE_B, "授权外项目");
        String biz = bizCookie();
        assertThat(code(postAs(biz, SAVE_URL, detailBody(CODE, "2026-11", "2026-11-01",
                "2026-11-07", lineOf(100), null, null)))).isEqualTo("OK");
        String plain = financeSession(PLAIN_USER, FIN_PLAIN_NICK, "oa_t01_fin_plain_rl", FIN_POINTS);
        String granted = financeSession(GRANTED_USER, FIN_GRANTED_NICK,
                "oa_t01_fin_granted_rl", FIN_POINTS);
        grantFinance(9102, GRANTED_USER, FIN_GRANTED_NICK);
        assertRejectedWithoutWrites(plain);
        assertGrantedFinanceCanInsertAndCorrect(granted);
        assertGrantDoesNotCrossProjects(granted);
    }

    private void assertRejectedWithoutWrites(String plain) {
        assertThat(code(getAs(plain, "/api/settleCustomer?project=" + CODE + "&month=2026-11")))
                .isEqualTo("STL-0041");
        assertThat(code(getAs(plain, "/api/settleCustomerMonths?project=" + CODE)))
                .isEqualTo("STL-0041");
        assertThat(code(getAs(plain, "/api/settleBizSummary?project=" + CODE + "&month=2026-11")))
                .isEqualTo("STL-0041");
        assertThat(code(postAs(plain, SAVE_URL, detailBody(CODE, "2026-11", "2026-11-08",
                "2026-11-14", lineOf(50), null, null)))).isEqualTo("STL-0041");
        Long periodId = currentPeriodId();
        assertThat(code(postAs(plain, SAVE_URL, detailBody(CODE, "2026-11", "2026-11-01",
                "2026-11-07", lineOf(999), periodId, "越权更正")))).isEqualTo("STL-0041");
        for (String denied : List.of(pmCookie(), employeeCookie())) {
            assertThat(code(postAs(denied, SAVE_URL, detailBody(CODE, "2026-11", "2026-11-08",
                    "2026-11-14", lineOf(50), null, null)))).isEqualTo("STL-0041");
        }
        assertThat(settleCount(CODE)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer "
                + "where project_id = 9102 and deleted = false", String.class)).isEqualTo("100.00");
        assertThat(jdbc.queryForObject("select count(*) from biz_trail_record "
                + "where doc_type = 'customer_settlement'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer "
                + "where project_id = 9103 and deleted = false", Integer.class)).isZero();
    }

    private void assertGrantedFinanceCanInsertAndCorrect(String granted) {
        Map<String, Object> view = rowsOf(getAs(granted,
                "/api/settleCustomer?project=" + CODE + "&month=2026-11"));
        assertThat(view).containsEntry("total", "100.00").containsEntry("exists", true);
        // 空月 (2026-10) 由授权财务新建: 已录月份 (2026-11) 只允许更正原记录
        String created = postAs(granted, SAVE_URL, detailBody(CODE, "2026-10", "2026-10-01",
                "2026-10-07", lineOf(50), null, null));
        assertThat(code(created)).as(created).isEqualTo("OK");
        assertThat(dataOf(created)).containsEntry("total", "50.00").containsEntry("month", "2026-10");
        Long secondId = idOf(periodByStart(periodsOf(dataOf(created)), "2026-10-01"));
        String corrected = postAs(granted, SAVE_URL, detailBody(CODE, "2026-12", "2026-10-01",
                "2026-10-07", lineOf(60), secondId, "授权财务改金额与归属月"));
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        assertThat(dataOf(corrected)).containsEntry("month", "2026-12")
                .containsEntry("total", "60.00");
        assertThat(monthView(bizCookie(), CODE, "2026-11")).containsEntry("total", "100.00");
        assertThat(monthView(bizCookie(), CODE, "2026-12")).containsEntry("total", "60.00");
        assertThat(monthView(bizCookie(), CODE, "2026-10")).containsEntry("exists", false);
        assertThat(jdbc.queryForObject("select amount_total::text || '|' || version || '|' || "
                + "settlement_mode from settle_customer where id = ?", String.class, secondId))
                .isEqualTo("60.00|2|detail");
        Map<String, Object> trail = timelineRows(cookie, "project=" + CODE + "&doc=CS-" + secondId)
                .stream().filter(r -> "CORRECT".equals(r.get("action"))).findFirst().orElseThrow();
        assertThat(trail).containsEntry("reason", "授权财务改金额与归属月")
                .containsEntry("actorName", FIN_GRANTED_NICK);
        assertThat(String.valueOf(trail.get("operatedAt"))).isNotBlank();
        Map<String, Map<String, Object>> changes = changesOf(trail);
        assertThat(changes.get("amount")).containsEntry("before", "50.00").containsEntry("after", "60.00");
        assertThat(changes.get("attribution_month"))
                .containsEntry("before", "2026-10").containsEntry("after", "2026-12");
    }

    private void assertGrantDoesNotCrossProjects(String granted) {
        String other = postAs(granted, SAVE_URL, detailBody(CODE_B, "2026-11", "2026-11-01",
                "2026-11-07", lineOf(10), null, null));
        assertThat(code(other)).isEqualTo("STL-0041");
        assertThat(settleCount(CODE_B)).isZero();
    }

    private Long currentPeriodId() {
        Map<String, Object> view = monthView(cookie, CODE, "2026-11");
        return idOf(periodsOf(view).get(0));
    }

    private int settleCount(String code) {
        return jdbc.queryForObject("select count(*) from settle_customer s join prj_project p "
                + "on p.id = s.project_id where p.code = ? and s.deleted = false", Integer.class, code);
    }
}
