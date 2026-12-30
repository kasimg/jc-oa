package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商会话结算白名单投影集成测试 (计划档-门户流程节点收口 §3.3, S1–S6): 供应商会话读两表与写端点
 * 回包一律走投影 (申请 state 五词/steps 只留供应商确认且 acct 空/batch 空, 结算单 state 九词/
 * logs 词面清洗/内部字段清空/payments 去 note); 非供应商四角色读两表逐键原样。
 */
class SettleSupplierProjectionTest extends SettleSupplierProjectionSupport {

    @Test
    @DisplayName("S1 供应商会话 settleApplies: 草稿整行隐藏 (ADR-0022), 其余七行 state 五词、steps 只留供应商确认(acct 空)、batch 空、pm/lines 保留")
    @SuppressWarnings("unchecked")
    void supplierApplyRowsProjectToFiveWords() {
        seedApplies();
        String sup = supplierSession();
        List<Map<String, Object>> allRows =
                (List<Map<String, Object>>) TestTableReader.rows(rest, cookieHeader(sup), "settleApplies");
        assertThat(allRows).extracting(r -> r.get("id")).doesNotContain("SA-2607-01");
        for (Object[] c : APPLIES) {
            if (Integer.valueOf(0).equals(c[1])) {
                continue;
            }
            Map<String, Object> row = rowOf(sup, "settleApplies", (String) c[0]);
            assertThat(row).as("row " + c[0]).containsEntry("state", c[3])
                    .containsEntry("pm", INITIATOR).containsEntry("batch", "")
                    .containsEntry("supplierConfirmed", c[2]);
            assertThat((List<Object>) row.get("attachments")).isEmpty();
            List<Map<String, Object>> steps = (List<Map<String, Object>>) row.get("steps");
            assertThat(steps).as("steps " + c[0]).hasSize(Boolean.TRUE.equals(c[2]) ? 1 : 0);
            assertThat(steps).allSatisfy(s -> assertThat(s).containsEntry("node", "供应商确认")
                    .containsEntry("acct", "").containsEntry("who", "张三"));
            List<Map<String, Object>> lines = (List<Map<String, Object>>) row.get("lines");
            assertThat(lines).singleElement().satisfies(l -> assertThat(l)
                    .containsEntry("type", "语音转写").containsEntry("qty", "10"));
        }
    }

    @Test
    @DisplayName("S2 供应商会话 settleBills: state 九词、内部字段清空、payments 去 note、金额材料保留")
    @SuppressWarnings("unchecked")
    void supplierBillRowsProjectToNineWordsAndClearInternalFields() {
        seedBills();
        String sup = supplierSession();
        for (Object[] c : BILLS) {
            assertThat(rowOf(sup, "settleBills", (String) c[0])).as("bill " + c[0])
                    .containsEntry("state", c[2]).containsEntry("amount", "1000.00")
                    .containsEntry("payNote", "").containsEntry("payNoteLogs", List.of())
                    .containsEntry("costAt", "").containsEntry("costNode", "")
                    .containsEntry("flowMatched", "0.00").containsEntry("genAcct", "").containsEntry("genBy", "");
        }
        Map<String, Object> first = rowOf(sup, "settleBills", "SB-2611-01");
        assertThat(first.get("applies")).isEqualTo(List.of("SA-2699-01"));
        assertThat(first).containsEntry("month", "2026-01").containsEntry("payMonth", "2026-01");
        List<Map<String, Object>> pays = (List<Map<String, Object>>) first.get("payments");
        assertThat(pays).singleElement().satisfies(p -> assertThat(p).containsEntry("who", "我方")
                .containsEntry("note", "").containsEntry("amount", "400.00"));
        assertThat(rowOf(sup, "settleBills", "SB-2611-08")).containsEntry("rejectNote", "请补充盖章件");
        assertThat(rowOf(sup, "settleBills", "SB-2611-09")).containsEntry("rejectNote", "材料不全");
        assertThat((List<Map<String, Object>>) rowOf(sup, "settleBills", "SB-2611-06").get("stampFiles"))
                .singleElement().satisfies(f -> assertThat(f).containsKey("name"));
    }

    @Test
    @DisplayName("S2 供应商会话 settleBills logs: act 映射供应商词面、内部动作 who=我方、acct 空、detail 剥禁词段")
    @SuppressWarnings("unchecked")
    void supplierBillLogsMappedAndScrubbed() {
        seedBills();
        String sup = supplierSession();
        for (Object[] c : BILLS) {
            String code = (String) c[0];
            List<Map<String, Object>> logs =
                    (List<Map<String, Object>>) rowOf(sup, "settleBills", code).get("logs");
            List<Object[]> expect = Arrays.stream(LOGS).filter(l -> code.equals(l[0])).toList();
            assertThat(logs).as("logs " + code).hasSize(expect.size());
            for (int i = 0; i < expect.size(); i++) {
                assertThat(logs.get(i)).as("act " + expect.get(i)[1])
                        .containsEntry("act", expect.get(i)[4]).containsEntry("acct", "");
                if (!"进度更新".equals(expect.get(i)[4])) {
                    assertThat(logs.get(i)).as("who " + expect.get(i)[1])
                            .containsEntry("who", expect.get(i)[5]);
                }
            }
        }
        assertThat(detailOf(sup, "SB-2611-01", 0)).contains("聚合 1 张已结算申请").doesNotContain("待财务审批");
        assertThat(detailOf(sup, "SB-2611-02", 0)).contains("盖章件 1 份 + 发票 1 份").doesNotContain("待财务确认");
        assertThat(detailOf(sup, "SB-2611-04", 0)).contains("已付 400").contains("累计已付 400");
        assertThat(detailOf(sup, "SB-2611-05", 0)).contains("支付成功").doesNotContain("成本计入")
                .doesNotContain("生产成本").doesNotContain("外协采购");
    }

    @Test
    @DisplayName("S3 非供应商会话 (admin/pm/商务/财务) 读两表: 内部 state/steps/logs/字段原样")
    void internalRoleReadsKeepInternalShapes() {
        seedApplies();
        seedBills();
        Map<String, String> sessions = Map.of("admin", cookie,
                "pm", internalSession("proj_pm", "pm"),
                "biz", internalSession("proj_biz", "business"),
                "fin", internalSession("proj_fin", "finance"));
        for (Map.Entry<String, String> e : sessions.entrySet()) {
            assertInternalApply(e.getKey(), e.getValue());
            assertInternalBill(e.getKey(), e.getValue());
        }
    }

    @Test
    @DisplayName("S4 供应商会话 GET settleApplies 全文: 无内部态词/节点词/内部人名账号")
    void supplierApplyResponseLeaksNoInternalWords() {
        seedApplies();
        String raw = TestTableReader.raw(rest, cookieHeader(supplierSession()), "settleApplies");
        assertThat(raw).doesNotContain(APPLY_BANNED);
    }

    @Test
    @DisplayName("S5 供应商会话 GET settleBills 全文: 无内部态词/节点词/成本科目/内部人名账号")
    void supplierBillResponseLeaksNoInternalWords() {
        seedBills();
        String raw = TestTableReader.raw(rest, cookieHeader(supplierSession()), "settleBills");
        assertThat(raw).doesNotContain(BILL_BANNED);
        assertThat(raw).doesNotContain("内部付款备注").doesNotContain("E2-4").doesNotContain("2026-08-15");
    }

    @Test
    @DisplayName("S6 供应商会话 /settle/pass /settle/reject 回包同申请投影, 不泄内部字段词人名账号")
    @SuppressWarnings("unchecked")
    void supplierApplyWriteResponsesAreProjected() {
        seedWriteCases();
        String sup = supplierSession();
        String pass = postAs(sup, "/api/settle/pass", Map.of("id", "SA-2607-01", "who", "张三"));
        assertThat(code(pass)).as(pass).isEqualTo("OK");
        Map<String, Object> passed = JsonPath.parse(pass).read("$.data");
        assertThat(passed).containsEntry("state", "已确认").containsEntry("batch", "")
                .containsEntry("pm", INITIATOR);
        List<Map<String, Object>> steps = (List<Map<String, Object>>) passed.get("steps");
        assertThat(steps).singleElement().satisfies(s -> assertThat(s)
                .containsEntry("node", "供应商确认").containsEntry("acct", ""));
        assertThat(pass).doesNotContain(APPLY_BANNED);
        String reject = postAs(sup, "/api/settle/reject",
                Map.of("id", "SA-2607-02", "note", "材料需更正", "who", "张三"));
        assertThat(code(reject)).as(reject).isEqualTo("OK");
        Map<String, Object> rejected = JsonPath.parse(reject).read("$.data");
        assertThat(rejected).containsEntry("state", "已回退").containsEntry("note", "材料需更正");
        assertThat(reject).doesNotContain(APPLY_BANNED);
    }

    @Test
    @DisplayName("S6 供应商会话 /bill-generate /bill-upload /bill-withdraw 回包同结算单投影")
    @SuppressWarnings("unchecked")
    void supplierBillWriteResponsesAreProjected() {
        seedWriteCases();
        String sup = supplierSession();
        String gen = postAs(sup, "/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(gen)).as(gen).isEqualTo("OK");
        Map<String, Object> created = JsonPath.parse(gen).read("$.data.created[0]");
        assertThat(created).containsEntry("state", "已发起");
        assertBillProjected(created);
        assertThat(gen).doesNotContain(BILL_BANNED);
        String up = postAs(sup, "/api/settle/bill-upload", Map.of("id", "SB-2611-12", "who", "张三", "files", realFiles()));
        assertThat(code(up)).as(up).isEqualTo("OK");
        Map<String, Object> uploaded = JsonPath.parse(up).read("$.data");
        assertThat(uploaded).containsEntry("state", "材料已提交");
        assertBillProjected(uploaded);
        assertThat(up).doesNotContain(BILL_BANNED);
        String wd = postAs(sup, "/api/settle/bill-withdraw", Map.of("id", "SB-2611-11"));
        assertThat(code(wd)).as(wd).isEqualTo("OK");
        Map<String, Object> withdrawn = JsonPath.parse(wd).read("$.data");
        assertThat(withdrawn).containsEntry("state", "已退回");
        assertBillProjected(withdrawn);
        assertThat(wd).doesNotContain(BILL_BANNED);
    }

    @Test
    @DisplayName("S7 供应商会话 steps 只留最后一次驳回之后的本轮供应商确认（内部驳回不残留旧确认）")
    @SuppressWarnings("unchecked")
    void supplierApplyStepsOnlyAfterLastReject() {
        seedStaleConfirmCases();
        String sup = supplierSession();
        assertThat((List<Object>) rowOf(sup, "settleApplies", "SA-2607-91").get("steps"))
                .as("总经办驳回后重提回待确认: 上一轮确认不外发").isEmpty();
        List<Map<String, Object>> selfReject = (List<Map<String, Object>>)
                rowOf(sup, "settleApplies", "SA-2607-93").get("steps");
        assertThat(selfReject).singleElement().satisfies(s -> assertThat(s)
                .containsEntry("node", "供应商确认").containsEntry("ok", false)
                .containsEntry("who", "张三").containsEntry("acct", ""));
    }

    /** S7 桩: 91=内部驳回后重提回待确认 / 93=供应商自驳 */
    private void seedStaleConfirmCases() {
        insertApply(9321, "SA-2607-91", 9101, "投影供应商", 9101, "2026-07", 2, 2, "镇江嘉创", 3, "100");
        insertStep(9321, "PM 提交", 1, "沈枭雄", "内部意见", "2026-07-31 18:20:00");
        insertStep(9321, "商务审批", 2, "林川", "", "2026-08-01 09:10:00");
        insertStep(9321, "供应商确认", 2, "张三", "", "2026-08-02 10:00:00");
        insertStep(9321, "总经办审批", 3, "王建国", "数量有误", "2026-08-03 10:00:00");
        insertStep(9321, "PM 提交", 1, "沈枭雄", "修改后重新提交", "2026-08-04 10:00:00");
        insertStep(9321, "商务审批", 2, "林川", "", "2026-08-05 10:00:00");
        insertApply(9323, "SA-2607-93", 9101, "投影供应商", 9101, "2026-07", 6, 2, "镇江嘉创", 3, "100");
        insertStep(9323, "PM 提交", 1, "沈枭雄", "内部意见", "2026-07-31 18:20:00");
        insertStep(9323, "商务审批", 2, "林川", "", "2026-08-01 09:10:00");
        insertStep(9323, "供应商确认", 2, "张三", "", "2026-08-02 10:00:00");
        insertStep(9323, "供应商确认", 3, "张三", "材料需更正", "2026-08-03 10:00:00");
        insertLine(9321, "语音转写", "条", "10", "1", "10", "0");
        jdbc.update("update settle_apply_step set version = 2, created_by = ? where apply_id in (9321, 9323)",
                smokeUserId);
        jdbc.update("update settle_apply_step set version = 1 where apply_id in (9321, 9323) "
                + "and node = '供应商确认' and action = 2 and operator_name = '张三'");
    }
}
