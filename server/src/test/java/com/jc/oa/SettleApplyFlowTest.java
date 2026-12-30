package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算申请状态机集成测试 (契约 §2 /create /draft-submit /pass /reject /resubmit):
 * create 草稿/提交双形态 + 项目留痕、draft-submit steps.unshift 语义、
 * 五节点 pass 全链到已结算、驳回必填意见回退 ver+1 → resubmit 重走全链、
 * 状态闸 STL-0002、打款月份 STL-0004、表单校验 STL-0005。
 */
public class SettleApplyFlowTest extends SettleTestSupport {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @SuppressWarnings("unchecked")
    void createSubmittedBuildsApplyWithPmStepAndProjectLog() {
        ensureFixtures();
        String body = post("/api/settle/create", Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月中月末各半", "note", "9 月量",
                "lines", List.of(line("内容审核", 1000, 0.8)), "asDraft", false));

        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> row = applyRow(jsonId(body));
        // code = SA-YYMM-NNN 按结算周期月递增 (前端 nextApplyId 同式)
        assertThat((String) row.get("id")).matches("SA-2609-\\d{3}");
        assertThat(row).containsEntry("state", "待商务审批").containsEntry("ver", 1)
                .containsEntry("payer", "镇江嘉创").containsEntry("note", "9 月量")
                .containsEntry("sup", "S-9101").containsEntry("proj", "PRJ-Q1");
        List<Map<String, Object>> steps = (List<Map<String, Object>>) row.get("steps");
        assertThat(steps).hasSize(1);
        assertThat(steps.get(0)).containsEntry("node", "PM 提交").containsEntry("ok", true)
                .containsEntry("who", SMOKE_NAME).containsEntry("role", "项目经理")
                .containsEntry("note", "9 月量");
        // 明细: amount 传 "" → 服务端现算 qty×price (读侧 number)
        List<Map<String, Object>> lines = (List<Map<String, Object>>) row.get("lines");
        assertThat(lines.get(0)).containsEntry("qty", "1000").containsEntry("price", "0.8")
                .containsEntry("amount", "800.00");
        // 项目留痕照前端 raw.logs.unshift (act=发起结算申请)
        Integer logs = jdbc.queryForObject(
                "select count(*) from prj_change_log where action = '发起结算申请' "
                        + "and detail like '流测供应商 2026-09 金额%'", Integer.class);
        assertThat(logs).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void createDraftKeepsStepsEmptyThenDraftSubmitPushes() {
        ensureFixtures();
        post("/api/settle/create", Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(line("录音转写", 40, 55)), "asDraft", true));
        Map<String, Object> draft = firstApply();
        assertThat(draft).containsEntry("state", "草稿");
        assertThat((List<Object>) draft.get("steps")).isEmpty();

        String out = post("/api/settle/draft-submit", Map.of("id", draft.get("id")));
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> row = applyRow((String) draft.get("id"));
        assertThat(row).containsEntry("state", "待商务审批");
        // steps.unshift(PM 提交·who=发起人·note=备注||'') 照 mock submitDraft
        List<Map<String, Object>> steps = (List<Map<String, Object>>) row.get("steps");
        assertThat(steps).hasSize(1);
        assertThat(steps.get(0)).containsEntry("node", "PM 提交").containsEntry("who", SMOKE_NAME)
                .containsEntry("note", "");
        // 重复 draft-submit → STL-0002 (仅草稿可提交)
        assertThat(code(post("/api/settle/draft-submit", Map.of("id", draft.get("id")))))
                .isEqualTo("STL-0002");
    }

    @Test
    @SuppressWarnings("unchecked")
    void passChainAdvancesFiveNodesToSettled() {
        String id = createSubmitted("月中（15日）全付");
        String[][] expect = {{"待供应商确认", "商务审批", "商务专员"}, {"待总经办审批", "供应商确认", "供应商"},
                {"待财务审批", "总经办审批", "总经办"}, {"已结算", "财务审批", "财务"}};
        for (String[] step : expect) {
            String out = post("/api/settle/pass", Map.of("id", id));
            assertThat(code(out)).isEqualTo("OK");
            Map<String, Object> row = applyRow(id);
            assertThat(row).containsEntry("state", step[0]);
            List<Map<String, Object>> steps = (List<Map<String, Object>>) row.get("steps");
            assertThat(steps.get(steps.size() - 1)).containsEntry("node", step[1])
                    .containsEntry("role", step[2]).containsEntry("who", SMOKE_NAME)
                    .containsEntry("ok", true);
        }
    }

    /** 门户供应商动作: who = main 联系人名 (业务字段, 契约 A4 例外) 落留痕; 冒名 → STL-0005 */
    @Test
    @SuppressWarnings("unchecked")
    void passWhoIsBusinessFieldCheckedAgainstMainContact() {
        ensureFixtures();
        String id = createSubmitted("月末全付");
        post("/api/settle/pass", Map.of("id", id));
        String out = post("/api/settle/pass", Map.of("id", id, "who", "张三"));
        assertThat(code(out)).isEqualTo("OK");
        List<Map<String, Object>> steps = (List<Map<String, Object>>) applyRow(id).get("steps");
        assertThat(steps.get(steps.size() - 1)).containsEntry("node", "供应商确认")
                .containsEntry("who", "张三");
        String id2 = createSubmitted("月末全付");
        post("/api/settle/pass", Map.of("id", id2));
        assertThat(code(post("/api/settle/pass", Map.of("id", id2, "who", "路人甲"))))
                .isEqualTo("STL-0005");
    }

    /** 可选通过意见 note 写入本节点留痕; 空白/省略则留空串 */
    @Test
    @SuppressWarnings("unchecked")
    void passNotePersistsIntoStepTrailWhenProvided() {
        String id = createSubmitted("月末全付");
        assertThat(code(post("/api/settle/pass", Map.of("id", id, "note", "  核对结算额无误  ")))).isEqualTo("OK");
        assertThat(((List<Map<String, Object>>) applyRow(id).get("steps")).getLast()).containsEntry("note", "核对结算额无误");
        assertThat(code(post("/api/settle/pass", Map.of("id", id, "note", "供应商已核对")))).isEqualTo("OK");
        assertThat(((List<Map<String, Object>>) applyRow(id).get("steps")).getLast()).containsEntry("note", "供应商已核对");
        assertThat(code(post("/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
        assertThat(((List<Map<String, Object>>) applyRow(id).get("steps")).getLast()).containsEntry("note", "");
    }

    @Test
    @SuppressWarnings("unchecked")
    void rejectReturnsToInitiatorAndResubmitRestartsChain() {
        String id = createSubmitted("月末全付");
        // 驳回意见必填 (STL-0003)
        assertThat(code(post("/api/settle/reject", Map.of("id", id, "note", ""))))
                .isEqualTo("STL-0003");
        String out = post("/api/settle/reject", Map.of("id", id, "note", "付款方式与合同不符"));
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> row = applyRow(id);
        // 一律回发起人 (已回退) ver+=1 note=驳回意见 (照 mock rejectApply)
        assertThat(row).containsEntry("state", "已回退").containsEntry("ver", 2)
                .containsEntry("note", "付款方式与合同不符");
        List<Map<String, Object>> steps = (List<Map<String, Object>>) row.get("steps");
        assertThat(steps.get(steps.size() - 1)).containsEntry("node", "商务审批")
                .containsEntry("ok", false).containsEntry("note", "付款方式与合同不符");
    }

    @Test
    @SuppressWarnings("unchecked")
    void resubmitRestartsChainFromBusinessNode() {
        String id = createSubmitted("月末全付");
        post("/api/settle/reject", Map.of("id", id, "note", "付款方式与合同不符"));
        // resubmit → 待商务审批, 全链重走 (ver 不再动)
        assertThat(code(post("/api/settle/resubmit", Map.of("id", id)))).isEqualTo("OK");
        Map<String, Object> row = applyRow(id);
        assertThat(row).containsEntry("state", "待商务审批").containsEntry("ver", 2);
        List<Map<String, Object>> steps = (List<Map<String, Object>>) row.get("steps");
        assertThat(steps.get(steps.size() - 1)).containsEntry("node", "PM 提交")
                .containsEntry("note", "修改后重新提交").containsEntry("who", SMOKE_NAME);
        // 重走到已结算 (驳回回退 ver+1 重走, 契约 §4)
        for (int i = 0; i < 4; i++) {
            post("/api/settle/pass", Map.of("id", id));
        }
        assertThat(applyRow(id)).containsEntry("state", "已结算").containsEntry("ver", 2);
    }

    @Test
    void stateGatesAndFormValidationReject() {
        ensureFixtures();
        // create: payMonth < month → STL-0004; 非草稿缺 payer / 项目不存在 → STL-0005
        assertThat(code(createWith("2026-08", "镇江嘉创"))).isEqualTo("STL-0004");
        assertThat(code(createWith("2026-09", null))).isEqualTo("STL-0005");
        assertThat(code(createWith("2026-09", "镇江嘉创"))).isEqualTo("OK");
        // pass: 不存在单号 → STL-0001; 已结算再 pass → STL-0002; 草稿驳回 → STL-0002; resubmit 对待商务 → STL-0002
        assertThat(code(post("/api/settle/pass", Map.of("id", "SA-0000-404")))).isEqualTo("STL-0001");
        insertApply(9301, "SA-2609-901", 9101, "流测供应商", 9101, "2026-09", 5, 1, "镇江嘉创", 3, "100");
        assertThat(code(post("/api/settle/pass", Map.of("id", "SA-2609-901")))).isEqualTo("STL-0002");
        insertApply(9303, "SA-2609-903", 9101, "流测供应商", 9101, "2026-09", 0, 1, "镇江嘉创", 3, "100");
        assertThat(code(post("/api/settle/reject", Map.of("id", "SA-2609-903", "note", "x"))))
                .isEqualTo("STL-0002");
        insertApply(9302, "SA-2609-902", 9101, "流测供应商", 9101, "2026-09", 1, 1, "镇江嘉创", 3, "100");
        assertThat(code(post("/api/settle/resubmit", Map.of("id", "SA-2609-902"))))
                .isEqualTo("STL-0002");
    }

    /** 行级数量闸 (2026-10-28 刀): 负数 STL-0023 草稿同过拦; 全零 STL-0024 仅提交拦草稿放行 */
    @Test
    @SuppressWarnings("unchecked")
    void lineQtyGatesRejectNegativeAndAllZero() {
        ensureFixtures();
        String neg = post("/api/settle/create", Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(line("内容审核", -5, 1)), "asDraft", true));
        assertThat(code(neg)).isEqualTo("STL-0023");
        assertThat(message(neg)).isEqualTo("「内容审核」的结算数量不能小于 0");
        Map<String, Object> zeroLine = Map.of("type", "内容审核", "unit", "条", "qty", 0,
                "price", 1, "amount", "", "bonus", 0, "note", "");
        assertThat(code(post("/api/settle/create", Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(zeroLine), "asDraft", false))))
                .isEqualTo("STL-0024");
        assertThat(code(post("/api/settle/create", Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(zeroLine), "asDraft", true))))
                .isEqualTo("OK");
    }

    /** stage 载体刀 (2026-11-07): 明细行带环节 → 落 sys_field_data 载体 + 读视图读回 */
    @Test
    @SuppressWarnings("unchecked")
    void createWithStageLineLandsCarrierAndReadsBack() {
        ensureFixtures();
        // 组合闸 STL-0025 三键精确匹配: 明细 (type,unit,stage) 须命中供应商计价行 —— 带环节行先建
        insertSupItem(9101, 9101, "语音转写", "条", "初稿");
        post("/api/settle/create", Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(lineWithStage("语音转写", 100, 10, "初稿")), "asDraft", false));

        Map<String, Object> row = firstApply();
        List<Map<String, Object>> lines = (List<Map<String, Object>>) row.get("lines");
        assertThat(lines.get(0)).containsEntry("stage", "初稿");
        // 落库直证: 载体一行挂明细行 (uk_sys_field_data), data = {"stage":"初稿"}
        Integer carriers = jdbc.queryForObject(
                "select count(*) from sys_field_data where biz_object = 'settle_apply_line' "
                        + "and data->>'stage' = '初稿'", Integer.class);
        assertThat(carriers).isEqualTo(1);
    }

    // ---------- 造数小部件 ----------

    /** 提交态申请造数 (桩缺则补; passChain/reject/resubmit 直调本方法) */
    private String createSubmitted(String way) {
        ensureFixtures();
        post("/api/settle/create", Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-10",
                "payer", "镇江嘉创", "way", way,
                "lines", List.of(line("语音转写", 100, 10)), "asDraft", false));
        return (String) firstApply().get("id");
    }

    /** 桩缺则补 (同测试多申请复用; @BeforeEach 清段后首个用例自建) */
    private void ensureFixtures() {
        Integer n = jdbc.queryForObject(
                "select count(*) from sup_supplier where id = 9101", Integer.class);
        if (n == null || n == 0) {
            insertSup(9101, "流测供应商", "张三", "4402****9101");
            insertProject(9101, "PRJ-Q1", "流测项目");
            // 组合闸 STL-0025 放行侧: 各用例明细组合的供应商计价行 (空环节 = 测试行不传 stage)
            insertSupItem(9101, 9101, "内容审核", "条", "");
            insertSupItem(9101, 9101, "语音转写", "条", "");
            insertSupItem(9101, 9101, "录音转写", "条", "");
        }
    }

    /** create 变体系 (payMonth/payer 组合; 项目桩必挂) */
    private String createWith(String payMonth, String payer) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", "PRJ-Q1");
        body.put("sup", "S-9101");
        body.put("month", "2026-09");
        body.put("payMonth", payMonth);
        body.put("way", "月末全付");
        if (payer != null) {
            body.put("payer", payer);
        }
        body.put("lines", List.of(line("内容审核", 10, 1)));
        body.put("asDraft", false);
        return post("/api/settle/create", body);
    }

    /** 明细行 (amount 缺省 "" = 服务端现算 qty×price) */
    private Map<String, Object> line(String type, int qty, Number price) {
        return Map.of("type", type, "unit", "条", "qty", qty, "price", price,
                "amount", "", "bonus", 0, "note", "");
    }

    /** 明细行带环节 (stage 走 sys_field_data 载体, 组合闸三键匹配带环节计价行) */
    private Map<String, Object> lineWithStage(String type, int qty, Number price, String stage) {
        return Map.of("type", type, "unit", "条", "stage", stage, "qty", qty, "price", price,
                "amount", "", "bonus", 0, "note", "");
    }

    @SuppressWarnings("unchecked")
    private String jsonId(String body) {
        return JsonPath.parse(body).read("$.data.id", String.class);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> firstApply() {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("settleApplies");
        assertThat(rows).isNotEmpty();
        return rows.get(0);
    }
}
