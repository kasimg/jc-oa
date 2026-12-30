package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 门户投影硬化集成测试: rounds 不下发供应商会话 (主站仍可见); 红冲负数行照实下发且去备注/改我方;
 * 留痕「作废结算单」对外映射「已退回」。
 */
@Tag("data-safety")
class SettlePortalHardeningTest extends SettleSupplierProjectionSupport {

    @Test
    @SuppressWarnings("unchecked")
    void supplierSeesRoundsEmptyReversedPaymentsAndVoidLogMapped() {
        insertBill(9501, "SB-2612-PH1", 9101, "投影供应商", "2026-12", "300", "300", "0", 2, null, null);
        jdbc.update("update settle_bill set rounds = ?::jsonb where id = 9501", """
                [{"ver":1,"at":"2026-12-01 10:00:00","by":"傅财务","result":"已驳回","note":"材料不清",
                  "stampFiles":[{"id":"stamp-SB-2612-PH1-1","name":"旧章.pdf","size":100,
                    "type":"application/pdf","path":"p/s.pdf","at":"2026-12-01 09:00","by":"张三"}],
                  "invFiles":[]}]
                """);
        insertPayment(9501, "2026-12-01", "300", "内部付款备注", "付财务");
        long originalId = jdbc.queryForObject(
                "select id from settle_bill_payment where bill_id = 9501 order by id limit 1", Long.class);
        jdbc.update("""
                insert into settle_bill_payment (bill_id, pay_date, amount, note, operator_name,
                    reversed_payment_id, created_by, created_at)
                values (9501, '2026-12-02', -300, '内部红冲原因', '付财务', ?, ?, now())
                """, originalId, smokeUserId);
        insertBillLog(9501, "作废结算单", "傅财务", "错单作废（1 张申请已释放，可重新发起）", "2026-12-03 10:00:00");

        String sup = supplierSession();
        Map<String, Object> bill = rowOf(sup, "settleBills", "SB-2612-PH1");
        assertThat((List<Object>) bill.get("rounds")).isEmpty();
        List<Map<String, Object>> logs = (List<Map<String, Object>>) bill.get("logs");
        assertThat(logs).singleElement().satisfies(l -> assertThat(l)
                .containsEntry("act", "已退回").containsEntry("who", "我方"));
        List<Map<String, Object>> pays = (List<Map<String, Object>>) bill.get("payments");
        assertThat(pays).hasSize(2);
        assertThat(pays.get(0)).containsEntry("amount", "300.00").containsEntry("note", "")
                .containsEntry("who", "我方").containsEntry("reversed", true);
        assertThat(pays.get(1)).containsEntry("amount", "-300.00").containsEntry("note", "")
                .containsEntry("who", "我方").containsEntry("reversed", false);

        Map<String, Object> internal = rowOf(cookie, "settleBills", "SB-2612-PH1");
        assertThat((List<Object>) internal.get("rounds")).hasSize(1);
        List<Map<String, Object>> internalPays = (List<Map<String, Object>>) internal.get("payments");
        assertThat(internalPays.get(0)).containsEntry("note", "内部付款备注");
    }
}
