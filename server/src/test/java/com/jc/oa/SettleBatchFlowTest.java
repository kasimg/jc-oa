package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V236 结算批次化集成回归: /create-batch (同批 BT- 号 + 全或无)、/withdraw-batch (全或无)、
 * /draft-delete (物理删, 单号可复用)。会话 = 冒烟账号 (insertApply
 * 的发起人即它, 撤回「本人」闸与提交发起闸同源放行)。
 * /draft-submit-batch 于 2026-12-28 批量操作条重开 (见 SettleDraftSubmitBatchTest)。
 */
public class SettleBatchFlowTest extends SettleTestSupport {

    private long projectId;

    /** 直插申请自增 id (同一用例多张不撞主键) */
    private long nextApplyId = 9301;

    @BeforeEach
    void seedParty() {
        insertSup(9101, "批次测供应商甲", "张三", "4402****9101");
        // insertSup 联系人电话桩值固定, 两家并种撞 uk_sup_contact_phone —— 先挪开第一家的号再种第二家
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "批次测供应商乙", "李四", "4402****9102");
        projectId = insertProject(9101, "PRJ-BT", "批次测项目");
        insertSelfItem(projectId, "内容审核", "条", "");
        insertSupItem(projectId, 9101, "内容审核", "条", "");
        insertSupItem(projectId, 9102, "内容审核", "条", "");
    }

    // ---------------------------------------------------------------- ① create-batch

    @Test
    @DisplayName("两供应商一批发起 → 共一个 BT- 批次号, 单号各发各行可读 (读侧 batch 键直出)")
    @SuppressWarnings("unchecked")
    void twoSuppliersShareOneBatchCode() {
        String out = post("/api/settle/create-batch", Map.of("items", List.of(
                createReq(9101, "内容审核", "条", true),
                createReq(9102, "内容审核", "条", true))));
        assertThat(code(out)).isEqualTo("OK");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) data(out);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("batch")).asString().startsWith("BT-");
        assertThat(rows.get(0).get("batch")).isEqualTo(rows.get(1).get("batch"));
        assertThat(rows.get(0).get("id")).isNotEqualTo(rows.get(1).get("id"));
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_apply where batch_code like 'BT-%'", Long.class))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("批内一条组合闸不过 (STL-0025) → 整批回滚, 库里一张不落")
    void oneBadItemRollsBackTheWholeBatch() {
        // 坏明细换另一供应商: 同批同供应商会被 STL-0033 先拒, 走不到组合闸 STL-0025
        Map<String, Object> bad = new HashMap<>(createReq(9102, "内容审核", "条", true));
        bad.put("lines", List.of(lineReq("不存在的类型", "条")));
        String out = post("/api/settle/create-batch", Map.of("items", List.of(
                createReq(9101, "内容审核", "条", true), bad)));
        assertThat(code(out)).isEqualTo("STL-0025");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply", Long.class)).isZero();
    }

    // ---------------------------------------------------------------- ③ withdraw-batch

    @Test
    @DisplayName("两待商务一批撤回 → 双双回草稿, 各落一行撤回留痕")
    void withdrawAsOneBatch() {
        String a = applyAt("SA-BT-W01", 1);
        String b = applyAt("SA-BT-W02", 1);
        String out = post("/api/settle/withdraw-batch", Map.of("ids", List.of(a, b)));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(applyStatus(a)).isZero();
        assertThat(applyStatus(b)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_step s "
                + "join settle_apply x on x.id = s.apply_id where x.code = ? "
                + "and s.node = 'PM 撤回'", Long.class, a)).isEqualTo(1);
    }

    @Test
    @DisplayName("批内一张已推进到待供应商 (STL-0002) → 整批拒, 待商务的原地不动")
    void advancedRowBlocksTheWholeWithdraw() {
        String a = applyAt("SA-BT-W03", 1);
        String advanced = applyAt("SA-BT-W04", 2);
        String out = post("/api/settle/withdraw-batch", Map.of("ids", List.of(a, advanced)));
        assertThat(code(out)).isEqualTo("STL-0002");
        assertThat(applyStatus(a)).as("回滚后仍在待商务").isEqualTo(1);
    }

    // ---------------------------------------------------------------- ④ draft-delete 物理删

    @Test
    @DisplayName("删草稿 → 行与明细物理消失, 同号可重新落库 (不撞 uk); 非草稿拒 STL-0002")
    void draftDeleteIsPhysicalAndFreesTheCode() {
        String draft = draftAt("SA-BT-X01");
        String onChain = applyAt("SA-BT-X02", 1);
        assertThat(code(post("/api/settle/draft-delete", Map.of("ids", List.of(onChain)))))
                .as("只有草稿可删").isEqualTo("STL-0002");
        assertThat(applyStatus(onChain)).isEqualTo(1);

        long draftId = idOf(draft);
        String out = post("/api/settle/draft-delete", Map.of("ids", List.of(draft)));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where id = ?",
                Long.class, draftId)).as("物理删: 连 deleted=true 的行也不留").isZero();
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_apply_line where apply_id = ?",
                Long.class, draftId)).isZero();
        insertApply(nextApplyId++, draft, 9101, "批次测供应商甲", projectId, "2026-11", 0, 1,
                "镇江嘉创", 3, "100");
        assertThat(applyStatus(draft)).as("同号重新落库不撞 uk (逻辑删会造重号)").isZero();
    }

    // ---------------------------------------------------------------- 夹具

    /** /create-batch 的单条请求 (草稿态, 行组合走各自供应商计价) */
    private Map<String, Object> createReq(long supId, String type, String unit, boolean draft) {
        return Map.of("proj", "PRJ-BT", "sup", "S-%04d".formatted((int) supId),
                "month", "2026-11", "payMonth", "2026-12", "payer", "镇江嘉创",
                "way", "月中月末各半", "note", "", "asDraft", draft,
                "lines", List.of(lineReq(type, unit)));
    }

    private Map<String, Object> lineReq(String type, String unit) {
        return Map.ofEntries(
                Map.entry("type", type), Map.entry("unit", unit), Map.entry("stage", ""),
                Map.entry("qty", 10), Map.entry("price", 100), Map.entry("amount", ""),
                Map.entry("coef", ""), Map.entry("listPrice", ""),
                Map.entry("priceEdited", false), Map.entry("amountEdited", false),
                Map.entry("bonus", 0), Map.entry("note", ""));
    }

    /** 直插一张冒烟名下的草稿 (status=0) */
    private String draftAt(String code) {
        return applyAt(code, 0);
    }

    /** 直插一张冒烟名下的指定状态申请 (带一行明细) */
    private String applyAt(String code, int status) {
        long id = nextApplyId++;
        insertApply(id, code, 9101, "批次测供应商甲", projectId, "2026-11", status, 1,
                "镇江嘉创", 3, "100");
        insertLine(id, "内容审核", "条", "100", "1", "100", "0");
        return code;
    }

    private long idOf(String code) {
        return jdbc.queryForObject("select id from settle_apply where code = ?", Long.class, code);
    }

    private int applyStatus(String code) {
        Integer status = jdbc.queryForObject(
                "select status from settle_apply where code = ?", Integer.class, code);
        return status == null ? -1 : status;
    }

    @SuppressWarnings("unchecked")
    private Object data(String json) {
        return JsonPath.parse(json).read("$.data");
    }
}
