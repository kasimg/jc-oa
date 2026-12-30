package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 入链闸·发起入口集成测试 (提交态 /create 与 /create-batch):
 * 门户账号、金额合计大于 0、月份格式、全 0 明细、组合不在计价内均拒; 草稿保存不拦;
 * 开号后可提交; 批量发起限同一项目。
 */
class SettleEntryGateCreateTest extends SettleChainSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "入链供应商", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "入链供应商乙", "李四", "4402****9102");
        insertProject(9101, "PRJ-HD", "入链项目");
        insertProject(9102, "PRJ-HD2", "入链项目乙");
        for (long proj : new long[] {9101, 9102}) {
            for (long sup : new long[] {9101, 9102}) {
                insertSupItem(proj, sup, "语音转写", "条", "");
            }
        }
    }

    @Test
    void submittedCreateRequiresEnabledPortalAccountWhileDraftIsFree() {
        revokePortalAccount(9101, false);
        String rejected = post("/api/settle/create",
                applyBody("S-9101", false, List.of(line("语音转写", 10, 10))));
        assertThat(code(rejected)).isEqualTo("STL-0043");
        assertThat(message(rejected)).isEqualTo(
                "供应商「入链供应商」还没有系统账号（门户账号） —— 结算确认、上传盖章件与发票都要他本人操作");

        assertThat(code(post("/api/settle/create",
                applyBody("S-9101", true, List.of(line("语音转写", 10, 10)))))).isEqualTo("OK");
        grantPortalAccount(9101, "入链供应商");
        assertThat(code(post("/api/settle/create",
                applyBody("S-9101", false, List.of(line("语音转写", 10, 10)))))).isEqualTo("OK");

        revokePortalAccount(9101, true);
        assertThat(code(post("/api/settle/create",
                applyBody("S-9101", false, List.of(line("语音转写", 10, 10)))))).isEqualTo("STL-0043");
    }

    @Test
    void submittedCreateRequiresPositiveTotalWhileDraftIsFree() {
        String zero = post("/api/settle/create",
                applyBody("S-9101", false, List.of(line("语音转写", 1, 100, -100))));
        assertThat(code(zero)).isEqualTo("STL-0044");
        assertThat(message(zero)).isEqualTo("金额合计必须大于 0 —— 扣罚大于结算金额时请线下冲抵或并入下期");
        String negative = post("/api/settle/create",
                applyBody("S-9101", false, List.of(line("语音转写", 1, 100, -150))));
        assertThat(code(negative)).isEqualTo("STL-0044");
        assertThat(code(post("/api/settle/create",
                applyBody("S-9101", true, List.of(line("语音转写", 1, 100, -100)))))).isEqualTo("OK");
    }

    @Test
    void submittedCreateRejectsBadMonthFormat() {
        assertThat(code(post("/api/settle/create",
                applyBody("PRJ-HD", "S-9101", "2026-9", "2026-10", "月末全付", false,
                        List.of(line("语音转写", 10, 10)))))).isEqualTo("STL-0005");
        assertThat(code(post("/api/settle/create",
                applyBody("PRJ-HD", "S-9101", "2026-09", "2026/10", "月末全付", false,
                        List.of(line("语音转写", 10, 10)))))).isEqualTo("STL-0005");
        assertThat(code(post("/api/settle/create",
                applyBody("PRJ-HD", "S-9101", "2026-13", "2026-14", "月末全付", false,
                        List.of(line("语音转写", 10, 10)))))).isEqualTo("STL-0005");
        assertThat(code(post("/api/settle/create",
                applyBody("S-9101", false, List.of(line("语音转写", 10, 10)))))).isEqualTo("OK");
    }

    @Test
    void lineNegativePriceAndManualAmountRejected() {
        String negPrice = post("/api/settle/create",
                applyBody("S-9101", false, List.of(line("语音转写", 10, -1))));
        assertThat(code(negPrice)).isEqualTo("STL-0064");
        assertThat(message(negPrice)).contains("执行结算单价不能小于 0");
        Map<String, Object> manual = new java.util.LinkedHashMap<>();
        manual.put("type", "语音转写");
        manual.put("unit", "条");
        manual.put("qty", 10);
        manual.put("price", 1);
        manual.put("amount", -5);
        manual.put("amountEdited", true);
        manual.put("bonus", 0);
        manual.put("note", "");
        String negAmount = post("/api/settle/create",
                applyBody("S-9101", true, List.of(manual)));
        assertThat(code(negAmount)).isEqualTo("STL-0065");
        assertThat(message(negAmount)).contains("结算金额不能小于 0");

        manual.put("amountEdited", false);
        String negNotEdited = post("/api/settle/create",
                applyBody("S-9101", true, List.of(manual)));
        assertThat(code(negNotEdited)).isEqualTo("STL-0065");
        manual.remove("amountEdited");
        String negOmitted = post("/api/settle/create",
                applyBody("S-9101", true, List.of(manual)));
        assertThat(code(negOmitted)).isEqualTo("STL-0065");
    }

    @Test
    void submittedCreateStillChecksAllZeroLinesAndPricingCombos() {
        assertThat(code(post("/api/settle/create",
                applyBody("S-9101", false, List.of(line("语音转写", 0, 10)))))).isEqualTo("STL-0024");
        assertThat(code(post("/api/settle/create",
                applyBody("S-9101", false, List.of(line("未配置类型", 10, 10)))))).isEqualTo("STL-0025");
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchCreateRequiresSameProject() {
        Map<String, Object> item1 = applyBody("S-9101", true, List.of(line("语音转写", 10, 10)));
        Map<String, Object> item2 = applyBody("PRJ-HD2", "S-9101", "2026-09", "2026-10",
                "月末全付", true, List.of(line("语音转写", 10, 10)));
        String cross = post("/api/settle/create-batch", Map.of("items", List.of(item1, item2)));
        assertThat(code(cross)).isEqualTo("STL-0048");
        assertThat(message(cross)).isEqualTo("一批只能发起同一个项目的结算申请");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply", Integer.class)).isZero();

        String ok = post("/api/settle/create-batch", Map.of("items", List.of(
                applyBody("S-9101", true, List.of(line("语音转写", 10, 10))),
                applyBody("S-9102", true, List.of(line("语音转写", 10, 10))))));
        assertThat(code(ok)).isEqualTo("OK");
        List<Map<String, Object>> rows = dataList(ok);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("batch")).isEqualTo(rows.get(1).get("batch"));
    }
}
