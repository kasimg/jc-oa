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
 * settleBills 行 flowMatched 集成测试 (看板后台化同批 2026-11-07, 支出归集行后台化):
 * 结算单行新挂 flowMatched = 该单被流水核销合计 (fin 域窄窗口 FinFlowMatchQuery 按单一取,
 * 判据同 web docMatchedAmt: 已核销 + writeOffTo 指向该单, 方向不限, 已剔除行不进);
 * 支出归集行前端优先吃本格, 非名单角色不再出现「已付款 · 待核销」假显。
 * 无核销单 = 0 (getOrDefault 兜底)。
 */
public class SettleBillFlowMatchedTest extends SettleTestSupport {

    /** 流水/核销关系桩段 (fin 域 9400 段, 显式 id 自清) */
    private static final long FLOW_ID = 9401L;
    private static final long MATCH_ID = 9402L;

    @Test
    @SuppressWarnings("unchecked")
    void billRowsCarryFlowMatchedTotals() {
        insertSup(9101, "归集闸供应商", "张三", "4402****9101");
        insertBill(9501, "SB-2607-S9101", 9101, "归集闸供应商", "2026-07", "214800", "214800", "0", 2, null, null);
        // 两笔核销流水指向 SB-2607-S9101: 400 + 100 = 500; 一笔收入方向也计 (方向不限);
        // 一笔已剔除行不进; 另一单的核销不串
        jdbc.update("""
                insert into bank_flow (id, bank_account_id, trade_date, direction, amount, summary, counterparty)
                OVERRIDING SYSTEM VALUE
                values (?, (select id from sup_bank_account limit 1), DATE '2026-08-01', 1, 400, '归集甲款', '端点物业公司'),
                       (?, (select id from sup_bank_account limit 1), DATE '2026-08-02', 1, 100, '归集乙款', '端点物业公司'),
                       (?, (select id from sup_bank_account limit 1), DATE '2026-08-03', 2, 40, '退款冲销', '端点物业公司'),
                       (?, (select id from sup_bank_account limit 1), DATE '2026-08-04', 1, 999, '被剔除流水', '端点物业公司')
                """, FLOW_ID, FLOW_ID + 1, FLOW_ID + 2, FLOW_ID + 3);
        jdbc.update("""
                insert into bank_flow_match (flow_id, kind, doc_id, doc_code, mode, alloc, operator_name)
                values (?, 1, 0, 'SB-2607-S9101', '单号直配', '[]'::jsonb, '冒烟账号'),
                       (?, 1, 0, 'SB-2607-S9101', '单号直配', '[]'::jsonb, '冒烟账号'),
                       (?, 1, 0, 'SB-2607-S9101', '单号直配', '[]'::jsonb, '冒烟账号'),
                       (?, 1, 0, 'SB-2607-S9101', '单号直配', '[]'::jsonb, '冒烟账号')
                """, FLOW_ID, FLOW_ID + 1, FLOW_ID + 2, FLOW_ID + 3);
        jdbc.update("update bank_flow set excluded = 1 where id = ?", FLOW_ID + 3);
        insertBill(9502, "SB-2606-S9101", 9101, "归集闸供应商", "2026-06", "165000", "165000", "0", 1, null, null);

        List<Map<String, Object>> rows = billsRows();
        Map<String, Object> bill = rows.stream()
                .filter(r -> "SB-2607-S9101".equals(r.get("id"))).findFirst().orElseThrow();
        // 400 + 100 (支出) + 40 (收入方向也计) = 540; 已剔除的 999 不进
        assertThat(bill).containsEntry("flowMatched", "540.00");
        Map<String, Object> other = rows.stream()
                .filter(r -> "SB-2606-S9101".equals(r.get("id"))).findFirst().orElseThrow();
        assertThat(other).containsEntry("flowMatched", "0.00");
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> billsRows() {
        ResponseEntity<String> resp = rest.exchange("/api/settleBills", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return JsonPath.parse(resp.getBody()).read("$.data.rows");
    }
}
