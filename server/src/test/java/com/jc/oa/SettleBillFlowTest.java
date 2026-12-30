package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.jayway.jsonpath.JsonPath;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算单链集成测试 (契约 §2 /bill-upload /bill-finance-confirm /bill-paynote):
 * bill-upload 代传必须真实材料 (files 必填/各一份 STL-0006/路径空 STL-0005)、
 * finance-confirm 沿用成单拆批 (BR-STL-16.4) + 扩 pass/note 驳回、
 * bill-paynote (L09) 写列+留痕/无改动幂等/无状态闸/STL-0001。
 */
public class SettleBillFlowTest extends SettleTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void billUploadRequiresRealFilesAndGateRejectsWrongState() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        insertBill(9501, "SB-2607-S9101", 9101, "单测供应商", "2026-07", "214800", "214800", "0", 0, null, null);
        // 代传必须真实材料: files 缺省 / 空 / 某一类为空 → STL-0006; 路径空 → STL-0005
        assertThat(code(post("/api/settle/bill-upload", Map.of("id", "SB-2607-S9101")))).isEqualTo("STL-0006");
        assertThat(code(post("/api/settle/bill-upload", Map.of("id", "SB-2607-S9101",
                "files", Map.of("stamps", List.of(), "invs", List.of()))))).isEqualTo("STL-0006");
        Map<String, Object> stamp = file("盖章.pdf", "settle/test/s.pdf");
        assertThat(code(post("/api/settle/bill-upload", Map.of("id", "SB-2607-S9101",
                "files", Map.of("stamps", List.of(stamp), "invs", List.of()))))).isEqualTo("STL-0006");
        assertThat(code(post("/api/settle/bill-upload", Map.of("id", "SB-2607-S9101",
                "files", Map.of("stamps", List.of(file("盖章.pdf", " ")),
                        "invs", List.of(file("专票.pdf", "settle/test/i.pdf"))))))).isEqualTo("STL-0005");
        assertThat(code(post("/api/settle/bill-upload", Map.of("id", "SB-2607-S9101", "who", "张三",
                "files", Map.of("stamps", List.of(stamp), "invs", List.of(file("专票.pdf", "settle/test/i.pdf")))))))
                .isEqualTo("OK");
        Map<String, Object> row = billRow("SB-2607-S9101");
        assertThat(row).containsEntry("state", "待财务确认");
        assertThat((List<Map<String, Object>>) row.get("stampFiles")).singleElement().satisfies(f -> assertThat(f)
                .containsEntry("id", "stamp-SB-2607-S9101-1").containsEntry("name", "盖章.pdf")
                .containsEntry("size", 204800).containsEntry("type", "application/pdf")
                .containsEntry("path", "settle/test/s.pdf").containsEntry("by", "张三"));
        assertThat((List<Map<String, Object>>) row.get("invFiles")).singleElement().satisfies(f -> assertThat(f)
                .containsEntry("id", "inv-SB-2607-S9101-1").containsEntry("name", "专票.pdf")
                .containsEntry("path", "settle/test/i.pdf"));
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs.get(logs.size() - 1)).containsEntry("act", "上传材料并确认")
                .containsEntry("detail", "盖章件 1 份 + 发票 1 份，状态 → 待财务确认");
        assertThat(code(post("/api/settle/bill-upload", Map.of("id", "SB-2607-S9101",
                "files", realFiles())))).isEqualTo("STL-0002");
        assertThat(code(post("/api/settle/bill-upload", Map.of("id", "SB-0000-404", "files", realFiles()))))
                .isEqualTo("STL-0001");
    }

    @Test
    @SuppressWarnings("unchecked")
    void financeConfirmKeepsBatchFromGenerationAndRejects() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "单测项目");
        // L12/F78③: 拆批时点随成单 (BR-STL-16.4), 确认沿用 mid/end 不再重算 (旧「按下挂申请
        // way 现算」语义废除 —— 「生成后隔天再确认」两样数正是要消灭的)
        insertApply(9301, "SA-2607-001", 9101, "单测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 3, "148800");
        insertBill(9501, "SB-2607-S9101", 9101, "单测供应商", "2026-07", "214800", "214800", "0", 1,
                null, null);
        insertBillApply(9501, 9301);
        String out = post("/api/settle/bill-finance-confirm", Map.of("id", "SB-2607-S9101"));
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> row = billRow("SB-2607-S9101");
        assertThat(row).containsEntry("state", "待付款").containsEntry("mid", "214800.00")
                .containsEntry("end", "0.00");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs.get(logs.size() - 1)).containsEntry("act", "财务确认")
                .containsEntry("detail", "材料核对无误，进入待付款，拆批：月中 214,800 / 月末 0");

        // 通过带 note → 进 payNoteLogs (照 mock finConfirmPatch 通过分支附言)
        insertBill(9502, "SB-2606-S9101", 9101, "单测供应商", "2026-06", "165000", "165000", "0", 1,
                null, null);
        String out2 = post("/api/settle/bill-finance-confirm",
                Map.of("id", "SB-2606-S9101", "pass", true, "note", "月中批 6-15 网银"));
        assertThat(code(out2)).isEqualTo("OK");
        Map<String, Object> legacy = billRow("SB-2606-S9101");
        assertThat(legacy).containsEntry("mid", "165000.00").containsEntry("end", "0.00")
                .containsEntry("payNote", "月中批 6-15 网银");
        assertThat((List<Object>) legacy.get("payNoteLogs")).hasSize(1);
        // 状态闸: 对待付款单再确认 → STL-0002
        assertThat(code(post("/api/settle/bill-finance-confirm", Map.of("id", "SB-2607-S9101"))))
                .isEqualTo("STL-0002");
    }

    @Test
    @SuppressWarnings("unchecked")
    void billPayNoteWritesColumnAndLogIdempotentOnNoop() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        // 待付款 (status 2) 与支付成功 (status 3) 各一张: mock 无状态闸 (展示层才限三态), 两态都该能改
        insertBill(9501, "SB-2607-S9101", 9101, "单测供应商", "2026-07", "214800", "214800", "0", 2, null, null);
        insertBill(9502, "SB-2606-S9101", 9101, "单测供应商", "2026-06", "165000", "165000", "0", 3, "2026-06-15", "E2-4");
        String out = patch("/api/settle/bill-paynote",
                Map.of("id", "SB-2607-S9101", "note", "  月中批 8-15 网银  "));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("payNote", "月中批 8-15 网银");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) data(out).get("payNoteLogs");
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0)).containsEntry("who", SMOKE_NAME).containsEntry("from", "—")
                .containsEntry("to", "月中批 8-15 网银");
        assertThat(billRow("SB-2607-S9101")).containsEntry("payNote", "月中批 8-15 网银"); // 刷新口径真落库
        // 同值再点 = 无改动不写库, 留痕不重复 (mock payNotePatch 回 null 同判据)
        Map<String, Object> noop = data(patch("/api/settle/bill-paynote",
                Map.of("id", "SB-2607-S9101", "note", "月中批 8-15 网银")));
        assertThat((List<?>) noop.get("payNoteLogs")).hasSize(1);
        // 支付成功态照改 (无状态闸); 清空: 列归空串、留痕 to 记「—」
        assertThat(data(patch("/api/settle/bill-paynote", Map.of("id", "SB-2606-S9101", "note", "x"))))
                .containsEntry("payNote", "x");
        String cleared = patch("/api/settle/bill-paynote", Map.of("id", "SB-2606-S9101", "note", ""));
        assertThat(data(cleared)).containsEntry("payNote", "");
        List<Map<String, Object>> logs2 = (List<Map<String, Object>>) data(cleared).get("payNoteLogs");
        assertThat(logs2).hasSize(2);
        assertThat(logs2.get(1)).containsEntry("from", "x").containsEntry("to", "—");
        // 单号不存在 → STL-0001
        assertThat(code(patch("/api/settle/bill-paynote", Map.of("id", "SB-0000-404", "note", "x"))))
                .isEqualTo("STL-0001");
    }

    @Test
    void billApproveRejectsMissingReceivingAccountAndPassesWithAccount() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        insertBill(9501, "SB-2607-G901", 9101, "单测供应商", "2026-07", "100000", "100000", "0", 6, null, null);
        jdbc.update("update settle_bill set account_snapshot = '' where id = 9501");
        String denied = post("/api/settle/bill-approve", Map.of("id", "SB-2607-G901", "pass", true));
        assertThat(code(denied)).isEqualTo("STL-0052");
        assertThat(message(denied)).isEqualTo("这张单没有绑定收款账户 —— 请退回，让供应商重新发起并选择账户");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_log where bill_id = 9501",
                Integer.class)).isZero();
        // 纯空白同样视为缺少有效收款账户
        jdbc.update("update settle_bill set account_snapshot = '   ' where id = 9501");
        assertThat(code(post("/api/settle/bill-approve", Map.of("id", "SB-2607-G901", "pass", true))))
                .isEqualTo("STL-0052");
        // 有账户 → 正常通过到待供应商上传确认
        jdbc.update("update settle_bill set account_snapshot = '4402****9101' where id = 9501");
        String ok = post("/api/settle/bill-approve", Map.of("id", "SB-2607-G901", "pass", true));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(data(ok)).containsEntry("state", "待供应商上传确认");
        assertThat(jdbc.queryForObject("select status from settle_bill where id = 9501", Integer.class)).isZero();
    }

    private Map<String, Object> file(String name) {
        return file(name, null);
    }

    private Map<String, Object> file(String name, String path) {
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("name", name);
        file.put("size", 204800);
        file.put("type", "application/pdf");
        file.put("path", path);
        return file;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> data(String body) {
        return JsonPath.parse(body).read("$.data");
    }
}
