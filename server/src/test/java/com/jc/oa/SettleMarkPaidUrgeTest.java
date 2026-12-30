package com.jc.oa;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import com.jayway.jsonpath.JsonPath;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 付款与催促集成测试 (契约 §2 /mark-paid /urge-pm):
 * mark-paid 待付款→支付成功 costAt=今日 costNode=E2-4 (现金口径终态)、payNoteLogs、
 * 挂申请补「付款」节点去重、混入报销 id 静默跳过 (§5-B 双端点)、重复标记静默;
 * urge-pm 入参闸: 企业微信/邮件 2026-11-07 拍板不做, 收到即 STL-0028 拒且不落行; 说明超列宽 / pm、month 缺失 STL-0005。
 * 催办真发站内信、预览同源、渠道归一与留痕见 SettleUrgeNotifyTest。
 */
public class SettleMarkPaidUrgeTest extends SettleTestSupport {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @SuppressWarnings("unchecked")
    void markPaidSetsCashFieldsAndPayStepOnLinkedApplies() {
        insertSup(9101, "付测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "付测项目");
        insertApply(9301, "SA-2607-001", 9101, "付测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 3, "148800");
        insertStep(9301, "财务审批", 2, "周敏", "", "2026-08-02 08:50:00");
        insertBill(9501, "SB-2607-S9101", 9101, "付测供应商", "2026-07", "148800", "74400", "74400", 2,
                null, null);
        insertBillApply(9501, 9301);

        String out = post("/api/settle/mark-paid",
                Map.of("ids", List.of("SB-2607-S9101"), "note", "8 月 15 日网银批次"));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("updated", 1);
        Map<String, Object> row = billRow("SB-2607-S9101");
        // 现金口径: 支付成功=终态, costAt=今日, costNode=E2-4 (照 mock 挂点快照)
        assertThat(row).containsEntry("state", "支付成功").containsEntry("costAt", LocalDate.now().toString())
                .containsEntry("costNode", "E2-4");
        // V319: 批量 = 整额登记 (日期=今天), 已付合计=整额、待付 0、台账一笔
        assertThat(row).containsEntry("paidAmount", "148800.00").containsEntry("unpaidAmount", "0.00");
        List<Map<String, Object>> payments = (List<Map<String, Object>>) row.get("payments");
        assertThat(payments).hasSize(1);
        assertThat(payments.get(0)).containsEntry("date", LocalDate.now().toString())
                .containsEntry("amount", "148800.00").containsEntry("who", SMOKE_NAME);
        List<Map<String, Object>> payNoteLogs = (List<Map<String, Object>>) row.get("payNoteLogs");
        assertThat(payNoteLogs).hasSize(1);
        assertThat(payNoteLogs.get(0)).containsEntry("from", "—").containsEntry("to", "8 月 15 日网银批次")
                .containsEntry("who", SMOKE_NAME);
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs.get(logs.size() - 1)).containsEntry("act", "付款结果")
                .containsEntry("detail", "支付成功；成本计入「生产成本-项目成本 / 外协采购」；备注：8 月 15 日网银批次");
        // 挂申请补「付款」节点 (role=财务; ok=true)
        List<Map<String, Object>> steps = (List<Map<String, Object>>) applyRow("SA-2607-001").get("steps");
        assertThat(steps.get(steps.size() - 1)).containsEntry("node", "付款")
                .containsEntry("role", "财务").containsEntry("note", "8 月 15 日网银批次");
        // 重复标记 → 静默 (updated=0, 非报错); 付款节点去重不再追加
        assertThat(data(post("/api/settle/mark-paid", Map.of("ids", List.of("SB-2607-S9101")))))
                .containsEntry("updated", 0);
        List<Map<String, Object>> stepsAfter = (List<Map<String, Object>>) applyRow("SA-2607-001").get("steps");
        assertThat(stepsAfter).hasSize(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void markPaidSkipsReimburseIdsSilently() {
        insertSup(9101, "付测供应商", "张三", "4402****9101");
        insertBill(9501, "SB-2607-S9101", 9101, "付测供应商", "2026-07", "148800", "74400", "74400", 2,
                null, null);
        // 混入报销单 id (非本域) → 静默跳过, 结算单照常处理, updated 只计结算单 (契约 §2)
        String out = post("/api/settle/mark-paid",
                Map.of("ids", List.of("REIM-2609-001", "SB-2607-S9101", "SB-404-404")));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("updated", 1);
        assertThat(billRow("SB-2607-S9101")).containsEntry("state", "支付成功");
        // 报销表零改动 (双端点裁定: 报销 ids 走 /api/reim/mark-paid)
        Integer reimRows = jdbc.queryForObject(
                "select count(*) from reim_reimbursement where code = 'REIM-2609-001'", Integer.class);
        assertThat(reimRows).isEqualTo(0);
    }

    @Test
    void urgePmRejectsRemovedChannels() {
        // 企业微信/邮件 2026-11-07 拍板不做 (原弹窗两项选了也什么都没发): 旧页面或直调带来即从严拒, 不落行
        for (String ch : List.of("企业微信", "邮件")) {
            String out = post("/api/settle/urge-pm", Map.of("pm", "李四", "month", "2026-12",
                    "channels", List.of("站内消息", ch)));
            assertThat(code(out)).isEqualTo("STL-0028");
            assertThat(JsonPath.parse(out).read("$.message", String.class)).isEqualTo("催办只走站内消息，不支持「" + ch + "」");
        }
        Integer count = jdbc.queryForObject("select count(*) from settle_urge_log", Integer.class);
        assertThat(count).isZero();
    }

    @Test
    void urgePmRejectsNoteOverColumnWidth() {
        assertThat(code(post("/api/settle/urge-pm", Map.of("pm", "李四", "month", "2026-12",
                "note", "说".repeat(501))))).isEqualTo("STL-0005");
    }

    @Test
    void urgePmValidationReject() {
        assertThat(code(post("/api/settle/urge-pm", Map.of("pm", "", "month", "2026-12"))))
                .isEqualTo("STL-0005");
        assertThat(code(post("/api/settle/urge-pm", Map.of("pm", "张三", "month", ""))))
                .isEqualTo("STL-0005");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> data(String body) {
        return JsonPath.parse(body).read("$.data");
    }
}
