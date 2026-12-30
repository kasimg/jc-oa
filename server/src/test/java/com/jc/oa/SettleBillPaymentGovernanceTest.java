package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算单付款台账治理 (ticket 04): 红冲叠加补录早日期付款并最终付清时, 整单实际付清日剔除
 * 被红冲原行与红冲行, 取剩余有效正向流水最晚实际打款日, 同步落入归账日期 cost_at,
 * 付款台账与项目口径实付月份一致。
 */
class SettleBillPaymentGovernanceTest extends SettleChainSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "付款口径供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-PD", "付款口径项目");
        insertApply(9301, "SA-2612-PD01", 9101, "付款口径供应商", 9101, "2026-08", 5, 1,
                "镇江嘉创", 3, "400");
        insertBill(9501, "SB-2608-PD01", 9101, "付款口径供应商", "2026-08", "400", "400", "0", 2, null, null);
        insertBillApply(9501, 9301);
    }

    @AfterEach
    void resetClock() {
        OaTime.pinForTest(null);
    }

    @Test
    @SuppressWarnings("unchecked")
    void paidOffDateDropsReversedRowsAndSyncsBillCostDate() {
        OaTime.pinForTest(LocalDateTime.of(2026, 9, 1, 10, 0));
        assertThat(code(register("2026-08-20", 300, "先付"))).isEqualTo("OK");
        long first = paymentId();
        assertThat(code(post("/api/settle/bill-pay-reverse",
                Map.of("id", "SB-2608-PD01", "paymentId", first, "note", "记错红冲")))).isEqualTo("OK");
        OaTime.pinForTest(LocalDateTime.of(2026, 9, 5, 10, 0));
        assertThat(code(register("2026-08-25", 300, "重付"))).isEqualTo("OK");
        // 早于重付日的实际打款补录, 最终付清: 最晚有效打款日应为 2026-08-25
        String done = register("2026-08-10", 100, "补录早期");
        assertThat(code(done)).isEqualTo("OK");
        assertThat(data(done)).containsEntry("state", "支付成功")
                .containsEntry("costAt", "2026-08-25");
        assertThat(jdbc.queryForObject("select cost_at from settle_bill where id = 9501",
                java.sql.Date.class).toLocalDate().toString()).isEqualTo("2026-08-25");

        String rowsBody = get("/api/settlePayableRows?month=2026-08");
        assertThat(code(rowsBody)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(rowsBody).read("$.data.rows");
        Map<String, Object> row = rows.stream().filter(r -> "PRJ-PD".equals(r.get("proj")))
                .findFirst().orElseThrow();
        assertThat(row).containsEntry("supplierPaid", "400.00");
        Map<String, Object> paid = ((List<Map<String, Object>>) row.get("paidDetails")).get(0);
        assertThat(paid).containsEntry("paidDate", "2026-08-25")
                .containsEntry("paidMonth", "2026-08");
    }

    private String register(String date, Number amount, String note) {
        return post("/api/settle/bill-pay-register",
                Map.of("id", "SB-2608-PD01", "date", date, "amount", amount, "note", note));
    }

    @SuppressWarnings("unchecked")
    private long paymentId() {
        List<Map<String, Object>> pays = (List<Map<String, Object>>) billRow("SB-2608-PD01").get("payments");
        Object value = pays.get(0).get("id");
        return value instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(value));
    }
    @Test
    void firstBillUniqueIndexExcludesDeletedRows() {
        insertBill(9502, "SB-DEL-1", 9101, "付款口径供应商", "2026-07", "100", "100", "0", 2, null, null);
        jdbc.update("update settle_bill set deleted = true where id = 9502");
        insertBill(9503, "SB-DEL-2", 9101, "付款口径供应商", "2026-07", "100", "100", "0", 2, null, null);
        assertThat(jdbc.queryForObject("select count(*) from settle_bill where pay_month = '2026-07'",
                Integer.class)).isEqualTo(2);
    }

}
