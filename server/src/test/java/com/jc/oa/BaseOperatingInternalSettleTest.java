package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 05: 基地内部结算并发首录建单、参考量汇总（无任务=0/全经营任务）、
 * ADR-0005 金额精度、追加/更正/软删除留痕、末行删除与零元结算区分及对外链隔离测试。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class BaseOperatingInternalSettleTest extends BaseOperatingTaskTestSupport {

    static final String IS_LIST = "/api/base-operating/internal-settlement/list";
    static final String IS_OPTIONS = "/api/base-operating/internal-settlement/options";
    static final String IS_DETAIL = "/api/base-operating/internal-settlement/detail";
    static final String IS_LOGS = "/api/base-operating/internal-settlement/logs";
    static final String IS_LINE_SAVE = "/api/base-operating/internal-settlement/line/save";
    static final String IS_LINE_DELETE = "/api/base-operating/internal-settlement/line/delete";

    @BeforeEach
    @AfterEach
    void cleanInternalSettleTables() {
        cleanTables("base_internal_settlement_log", "base_internal_settlement_line", "base_internal_settlement");
    }

    @Test
    void concurrentFirstLineCreatesSingleUniqueHeaderAndSumsBothLines() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> f1 = pool.submit(() -> saveConcurrent(leadACookie, ready, go, "100", "1.50", "线程一"));
            Future<String> f2 = pool.submit(() -> saveConcurrent(pmOpCookie, ready, go, "200", "1.50", "线程二"));
            ready.await();
            go.countDown();
            assertThat(code(f1.get())).isEqualTo("OK");
            assertThat(code(f2.get())).isEqualTo("OK");
        } finally {
            pool.shutdownNow();
        }
        Long headerCount = jdbc.queryForObject(
                "select count(*) from base_internal_settlement where project_id = ? and base_id = ? and attribution_month = '2026-12' and deleted = false",
                Long.class, projectId, opBaseA);
        assertThat(headerCount).isEqualTo(1L);
        Map<String, Object> header = readHeader(fetchAs(IS_DETAIL + "?projectCode=" + PROJECT_CODE + "&baseId=" + opBaseA + "&ym=2026-12", leadACookie));
        assertThat(header.get("activeLineCount")).isEqualTo(2);
        assertThat(new BigDecimal(String.valueOf(header.get("amountTotal")))).isEqualByComparingTo("450.00");
        assertThat(header.get("statusText")).isEqualTo("已结算");
    }

    @Test
    void refDailyQtyZeroWhenNoTasks_andSumsAllOperatingTasksIgnoringLegacy() {
        String optsBefore = fetchAs(IS_OPTIONS + "?projectCode=" + PROJECT_CODE + "&baseId=" + opBaseA + "&ym=2026-12", leadACookie);
        List<Map<String, Object>> mounted = (List<Map<String, Object>>) ((Map<String, Object>) rows(optsBefore).get(0)).get("mountedDetails");
        assertThat(mounted).hasSize(1);
        assertThat(mounted.get(0).get("refDailyQty")).isEqualTo("0");
        assertThat(mounted.get(0).get("baseApPrice")).isEqualTo("1.5");

        assertThat(code(postAs(leadACookie, IS_LINE_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseA, "attributionMonth", "2026-12",
                "pricingDetailId", detail1Id, "approvedQty", "10", "unitPrice", "1.50")))).isEqualTo("OK");

        long tPerf = createOperatingTask(leadACookie, opBaseA, detail1Id, true, empLeadA);
        addOperatingMember(tPerf, empBaseA, "2026-12-01");
        assertThat(code(daily(empACookie, tPerf, "2026-12-03", empBaseA, 100))).isEqualTo("OK");

        long tNoPerf = createOperatingTask(leadACookie, opBaseA, detail1Id, false, empLeadA);
        addOperatingMember(tNoPerf, empBaseA, "2026-12-01");
        assertThat(code(daily(empACookie, tNoPerf, "2026-12-04", empBaseA, 50))).isEqualTo("OK");

        createLegacyTaskWithDaily("2026-12-05", 999, true);

        String detailAfter = fetchAs(IS_DETAIL + "?projectCode=" + PROJECT_CODE + "&baseId=" + opBaseA + "&ym=2026-12", leadACookie);
        List<Map<String, Object>> mAfter = JsonPath.parse(detailAfter).read("$.data.rows[0].mountedDetails", List.class);
        assertThat(mAfter.get(0).get("refDailyQty")).isEqualTo("150");
        assertThat(mAfter.get(0).get("taskCount")).isEqualTo(2);

        assertThat(code(postAs(leadACookie, IS_LINE_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseA, "attributionMonth", "2026-12",
                "pricingDetailId", detail2Id, "approvedQty", "10", "unitPrice", "1.00")))).isEqualTo("BASEOP-1052");
    }

    @Test
    void moneyPrecisionBoundariesAndHighPrecisionUnitPrice() {
        assertSaveOk("1000", "0.0055", 100, "0", "高精度千条", null);
        assertSaveOk("1", "1.0050", 50, "0", "系数50单次舍入", null);
        assertSaveOk("1", "1.0050", 100, "0", "逐行舍入1", null);
        assertSaveOk("1", "1.0050", 100, "0", "逐行舍入2", null);
        assertSaveOk("0", "0", 100, "0.005", "奖惩HALF_UP", null);

        String resp = fetchAs(IS_DETAIL + "?projectCode=" + PROJECT_CODE + "&baseId=" + opBaseA + "&ym=2026-12", leadACookie);
        List<Map<String, Object>> lines = JsonPath.parse(resp).read("$.data.rows[0].lines", List.class);
        assertThat(lines).hasSize(5);
        assertThat(lines.get(0).get("unitPrice")).isEqualTo("0.0055");
        assertThat(new BigDecimal(String.valueOf(lines.get(0).get("lineAmount")))).isEqualByComparingTo("5.50");
        assertThat(new BigDecimal(String.valueOf(lines.get(1).get("lineAmount")))).isEqualByComparingTo("0.50");
        assertThat(new BigDecimal(String.valueOf(lines.get(2).get("lineAmount")))).isEqualByComparingTo("1.01");
        assertThat(new BigDecimal(String.valueOf(lines.get(3).get("lineAmount")))).isEqualByComparingTo("1.01");
        assertThat(new BigDecimal(String.valueOf(lines.get(4).get("lineAmount")))).isEqualByComparingTo("0.01");
        assertThat(new BigDecimal(String.valueOf(readHeader(resp).get("amountTotal")))).isEqualByComparingTo("8.03");
    }

    @Test
    void editAndSoftDeleteRequireReason_keepHistory_andDistinguishUnsettledVsZeroSettled() {
        String created = assertSaveOk("10", "2.50", 100, "0", "首笔录入", null);
        long headerId = Long.parseLong(String.valueOf(readHeader(created).get("id")));
        List<Map<String, Object>> lines = JsonPath.parse(created).read("$.data.rows[0].lines", List.class);
        long lineId = Long.parseLong(String.valueOf(lines.get(0).get("id")));

        assertThat(code(postAs(leadACookie, IS_LINE_SAVE, Map.of(
                "lineId", lineId, "projectCode", PROJECT_CODE, "baseId", opBaseA,
                "attributionMonth", "2026-12", "pricingDetailId", detail1Id,
                "approvedQty", "12", "unitPrice", "2.50", "coef", 100, "bonus", "0")))).isEqualTo("BASEOP-1058");

        String edited = postAs(leadACookie, IS_LINE_SAVE, Map.of(
                "lineId", lineId, "projectCode", PROJECT_CODE, "baseId", opBaseA,
                "attributionMonth", "2026-12", "pricingDetailId", detail1Id,
                "approvedQty", "12", "unitPrice", "2.50", "coef", 100, "bonus", "5.00",
                "reason", "补录漏计数量并加奖励"));
        assertThat(code(edited)).isEqualTo("OK");
        assertThat(new BigDecimal(String.valueOf(JsonPath.parse(edited).read("$.data.header.amountTotal", String.class))))
                .isEqualByComparingTo("35.00");

        assertThat(code(postAs(leadACookie, IS_LINE_DELETE, Map.of("lineId", lineId, "reason", "  "))))
                .isEqualTo("BASEOP-1058");
        String afterDel = postAs(leadACookie, IS_LINE_DELETE, Map.of("lineId", lineId, "reason", "月份填错删除"));
        assertThat(code(afterDel)).isEqualTo("OK");
        assertThat(JsonPath.parse(afterDel).read("$.data.header.activeLineCount", Integer.class)).isEqualTo(0);
        assertThat(JsonPath.parse(afterDel).read("$.data.header.statusText", String.class)).isEqualTo("未结算");
        assertThat(JsonPath.parse(afterDel).read("$.data.header.id", String.class)).isEqualTo(String.valueOf(headerId));
        assertLogsAndZeroSettledAndExternalIsolation(headerId);
    }

    @Test
    void internalSettleLocksExecutionDetailAndUnlocksWhenAllLinesSoftDeleted() {
        String created = assertSaveOk("10", "2.00", 100, "0", "锁计价测试", null);
        long lineId = Long.parseLong(String.valueOf(
                ((List<Map<String, Object>>) JsonPath.parse(created).read("$.data.rows[0].lines", List.class))
                        .get(0).get("id")));
        String projLocked = fetchAs("/api/project/" + PROJECT_CODE, adminCookie);
        Map<String, Object> d1 = ((List<Map<String, Object>>) JsonPath.parse(projLocked)
                .read("$.data.rows[0].pricingRows[0].stages[0].details", List.class)).get(0);
        assertThat(d1.get("keyLocked")).isEqualTo(true);
        assertThat(d1.get("deleteLocked")).isEqualTo(true);
        assertThat((List<String>) d1.get("keyLockReasons")).contains("已被基地内部结算引用");

        assertThat(code(postAs(leadACookie, IS_LINE_DELETE, Map.of("lineId", lineId, "reason", "撤销锁")))).isEqualTo("OK");
        String projUnlocked = fetchAs("/api/project/" + PROJECT_CODE, adminCookie);
        Map<String, Object> d1After = ((List<Map<String, Object>>) JsonPath.parse(projUnlocked)
                .read("$.data.rows[0].pricingRows[0].stages[0].details", List.class)).get(0);
        assertThat(d1After.get("keyLocked")).isEqualTo(false);
    }

    private void assertLogsAndZeroSettledAndExternalIsolation(long headerId) {
        List<Map<String, Object>> logs = rows(fetchAs(IS_LOGS + "?settlementId=" + headerId, leadACookie));
        assertThat(logs).hasSize(3);
        assertThat(logs).extracting(m -> String.valueOf(m.get("action")))
                .containsExactly("DELETE_LINE", "UPDATE_LINE", "CREATE_LINE");

        String zeroSettled = assertSaveOk("10", "0", 100, "0", "零元内部结算", null);
        assertThat(JsonPath.parse(zeroSettled).read("$.data.rows[0].header.id", String.class))
                .isEqualTo(String.valueOf(headerId));
        assertThat(JsonPath.parse(zeroSettled).read("$.data.rows[0].header.activeLineCount", Integer.class)).isEqualTo(1);
        assertThat(JsonPath.parse(zeroSettled).read("$.data.rows[0].header.statusText", String.class))
                .isEqualTo("已结算 0 元");

        assertThat(jdbc.queryForObject("select count(*) from settle_apply where project_id = ?", Long.class, projectId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from fin_invoice where project_id = ?", Long.class, projectId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from base_operating_expense where base_id = ?", Long.class, opBaseA)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from base_expense_payment where base_id = ?", Long.class, opBaseA)).isZero();
    }

    private String saveConcurrent(String cookie, CountDownLatch ready, CountDownLatch go,
            String qty, String price, String remark) throws Exception {
        ready.countDown();
        go.await();
        return postAs(cookie, IS_LINE_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseA, "attributionMonth", "2026-12",
                "pricingDetailId", detail1Id, "approvedQty", qty, "unitPrice", price,
                "coef", 100, "bonus", "0", "remark", remark));
    }

    private String assertSaveOk(String qty, String price, int coef, String bonus, String remark, String reason) {
        String resp = postAs(leadACookie, IS_LINE_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseA, "attributionMonth", "2026-12",
                "pricingDetailId", detail1Id, "approvedQty", qty, "unitPrice", price,
                "coef", coef, "bonus", bonus, "remark", remark,
                "reason", reason == null ? "" : reason));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return fetchAs(IS_DETAIL + "?projectCode=" + PROJECT_CODE + "&baseId=" + opBaseA + "&ym=2026-12", leadACookie);
    }

    private static Map<String, Object> readHeader(String detailResp) {
        return JsonPath.parse(detailResp).read("$.data.rows[0].header", Map.class);
    }
}
