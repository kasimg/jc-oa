package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 修改重提本轮修改落库 (BT-050): /resubmit 带表头与明细时整份写回, 整批 items 逐行对位;
 * 旧客户端只带 id 仍兼容; 付款月早于周期 / 全零明细 / 组合不归属仍拒。
 */
public class SettleResubmitEditTest extends SettleTestSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "重提供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "重提供应商乙", "李四", "4402****9102");
        insertProject(9101, "PRJ-RE", "重提项目");
        insertSupItem(9101, 9101, "内容审核", "条", "");
        insertSupItem(9101, 9102, "内容审核", "条", "");
    }

    @Test
    void resubmitPersistsEditedHeaderAndLines() {
        String id = create("S-9101", "2026-12", "2027-01", "内容审核", 10, 100);
        reject(id);

        String out = post("/api/settle/resubmit", Map.of(
                "id", id, "month", "2026-11", "payMonth", "2026-12", "payer", "镇江嘉创",
                "way", "月末全付", "note", "改到 11 月",
                "lines", List.of(line("内容审核", 7, 30))));
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> row = applyRow(id);
        assertThat(row).containsEntry("state", "待商务审批")
                .containsEntry("month", "2026-11")
                .containsEntry("payMonth", "2026-12")
                .containsEntry("way", "月末全付")
                .containsEntry("note", "改到 11 月");
        assertThat(lines(row)).hasSize(1);
        assertThat(lines(row).get(0)).containsEntry("qty", "7").containsEntry("price", "30")
                .containsEntry("amount", "210.00");
    }

    @Test
    void resubmitRejectsInvalidEditWithoutChangingRow() {
        String id = create("S-9101", "2026-12", "2027-01", "内容审核", 10, 100);
        reject(id);

        assertThat(code(post("/api/settle/resubmit", Map.of(
                "id", id, "month", "2026-11", "payMonth", "2026-10", "payer", "镇江嘉创",
                "way", "月末全付", "note", "",
                "lines", List.of(line("内容审核", 7, 30)))))).isEqualTo("STL-0004");
        assertThat(code(post("/api/settle/resubmit", Map.of(
                "id", id, "month", "2026-11", "payMonth", "2026-12", "payer", "镇江嘉创",
                "way", "月末全付", "note", "",
                "lines", List.of(line("未配置组合", 7, 30)))))).isEqualTo("STL-0025");
        Map<String, Object> row = applyRow(id);
        assertThat(row).containsEntry("state", "已回退").containsEntry("month", "2026-12");
        assertThat(lines(row).get(0)).containsEntry("qty", "10");
    }

    @Test
    void batchResubmitAppliesPerRowEdits() throws Exception {
        String out = post("/api/settle/create-batch", Map.of("items", List.of(
                createBody("S-9101", "2026-12", "2027-01", 10, 100),
                createBody("S-9102", "2026-12", "2027-01", 20, 100))));
        assertThat(code(out)).isEqualTo("OK");
        List<String> ids = JsonPath.parse(out).read("$.data[*].id");
        assertThat(ids).hasSize(2);
        reject(ids.get(0));

        String res = post("/api/settle/resubmit", Map.of(
                "id", ids.get(0),
                "items", List.of(
                        Map.of("id", ids.get(0), "month", "2026-11", "payMonth", "2026-12",
                                "payer", "镇江嘉创", "way", "月末全付", "note", "甲改 11 月",
                                "lines", List.of(line("内容审核", 3, 50))),
                        Map.of("id", ids.get(1), "month", "2026-10", "payMonth", "2026-11",
                                "payer", "镇江嘉创", "way", "月中分批发",
                                "note", "乙改 10 月",
                                "lines", List.of(line("内容审核", 4, 60))))));
        assertThat(code(res)).isEqualTo("OK");
        Map<String, Object> a = applyRow(ids.get(0));
        Map<String, Object> b = applyRow(ids.get(1));
        assertThat(a).containsEntry("state", "待商务审批").containsEntry("month", "2026-11");
        assertThat(b).containsEntry("state", "待商务审批").containsEntry("month", "2026-10");
        assertThat(lines(a).get(0)).containsEntry("amount", "150.00");
        assertThat(lines(b).get(0)).containsEntry("amount", "240.00");
    }

    private String create(String sup, String month, String payMonth, String type, int qty, int price) {
        String out = post("/api/settle/create", createBody(sup, month, payMonth, qty, price, type));
        assertThat(code(out)).isEqualTo("OK");
        return JsonPath.read(out, "$.data.id");
    }

    private Map<String, Object> createBody(String sup, String month, String payMonth, int qty,
            int price) {
        return createBody(sup, month, payMonth, qty, price, "内容审核");
    }

    private Map<String, Object> createBody(String sup, String month, String payMonth, int qty,
            int price, String type) {
        return Map.of("proj", "PRJ-RE", "sup", sup, "month", month, "payMonth", payMonth,
                "payer", "镇江嘉创", "way", "月中月末各半", "note", "", "asDraft", false,
                "lines", List.of(line(type, qty, price)));
    }

    private static Map<String, Object> line(String type, int qty, int price) {
        return Map.of("type", type, "unit", "条", "qty", qty, "price", price,
                "amount", "", "bonus", 0, "note", "");
    }

    private void reject(String id) {
        assertThat(code(post("/api/settle/reject", Map.of("id", id, "note", "退回重提"))))
                .isEqualTo("OK");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> lines(Map<String, Object> row) {
        return (List<Map<String, Object>>) row.get("lines");
    }
}