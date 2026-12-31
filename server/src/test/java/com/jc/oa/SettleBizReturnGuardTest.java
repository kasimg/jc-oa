package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 商务退回边界集成测试: 部分成功 (已结算/挂单/草稿/已回退/不存在) + 越权与不可见防泄露 +
 * 快照漂移跳过 + 既有单节点驳回接口回归不变。
 */
@SuppressWarnings("unchecked")
class SettleBizReturnGuardTest extends BizReturnTestSupport {

    private static final String PREVIEW = "/api/settle/biz-return-preview";
    private static final String BATCH = "/api/settle/biz-return-batch";
    private static final String OWNER_USER = "br_guard_owner";
    private static final String OWNER_NAME = "链测·" + OWNER_USER;

    private String owner;

    @BeforeEach
    void seed() {
        insertBizSup(9101, "边界供应商甲", "张三");
        insertBizSup(9102, "边界供应商乙", "李四");
        insertProject(9101, "PRJ-BG", "边界项目", "管理员", OWNER_NAME);
        owner = roleSession(OWNER_USER, "business", "[\"act:settle.reject\"]");
    }

    @Test
    void partialSuccessSkipsNonReturnableWithExplicitReasonsAndKeepsFinancialBoundary() {
        insertApply(9301, "SA-2612-G01", 9101, "边界供应商甲", 9101, "2026-12", 1, 1, "镇江嘉创", 3, "400");
        insertApply(9302, "SA-2612-G02", 9101, "边界供应商甲", 9101, "2026-12", 5, 1, "镇江嘉创", 3, "400");
        insertApply(9303, "SA-2612-G03", 9101, "边界供应商甲", 9101, "2026-12", 5, 1, "镇江嘉创", 3, "400");
        insertBill(9511, "SB-2612-G1", 9101, "边界供应商甲", "2026-12", "400", "400", "0", 1, null, null);
        insertBillApply(9511, 9303);
        insertApply(9304, "SA-2612-G04", 9101, "边界供应商甲", 9101, "2026-12", 0, 1, "镇江嘉创", 3, "400");
        insertApply(9305, "SA-2612-G05", 9101, "边界供应商甲", 9101, "2026-12", 6, 2, "镇江嘉创", 3, "400");
        List<Map<String, Object>> items = List.of(item("SA-2612-G01"), item("SA-2612-G02"),
                item("SA-2612-G03"), item("SA-2612-G04"), item("SA-2612-G05"),
                item("SA-2612-G99"));
        Map<String, Object> req = body("调价退回", true, items);
        Map<String, Object> pv = data(postAs(owner, PREVIEW, req));
        assertThat(pv).containsEntry("totalApplies", 6).containsEntry("totalUnits", 6)
                .containsEntry("reversibleCount", 1).containsEntry("needConfirmCount", 0)
                .containsEntry("blockedCount", 5);
        String out = postAs(owner, BATCH, req);
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("result", "PARTIAL_SUCCESS")
                .containsEntry("successCount", 1).containsEntry("skippedCount", 5);
        List<Map<String, Object>> units = (List<Map<String, Object>>) data(out).get("units");
        assertThat(byBatch(units, "SA-2612-G01")).containsEntry("success", true)
                .containsEntry("newVersion", 2);
        assertThat(byBatch(units, "SA-2612-G02")).containsEntry("success", false)
                .containsEntry("blockCode", "SETTLED_FIN_REJECT")
                .containsEntry("blockMessage", "已结算申请须由财务执行已结算后驳回");
        assertThat(byBatch(units, "SA-2612-G03")).containsEntry("blockCode", "BOUND_ACTIVE_BILL")
                .containsEntry("blockMessage", "已挂在用结算单，请先由财务作废结算单后再由财务驳回");
        assertThat(byBatch(units, "SA-2612-G04")).containsEntry("blockCode", "BAD_STATE");
        assertThat(byBatch(units, "SA-2612-G05")).containsEntry("blockCode", "BAD_STATE");
        assertThat(byBatch(units, "SA-2612-G99")).containsEntry("blockCode", "NOT_FOUND")
                .containsEntry("blockMessage", "结算申请不存在或不可见");
        assertThat(statusOf(9301)).isEqualTo(6);
        assertThat(statusOf(9302)).isEqualTo(5);
        assertThat(statusOf(9303)).isEqualTo(5);
        assertThat(statusOf(9304)).isEqualTo(0);
        assertThat(statusOf(9305)).isEqualTo(6);
    }

    @Test
    void snapshotMismatchSkipsUnitAndMatchingSnapshotProceeds() {
        insertApply(9311, "SA-2612-G11", 9101, "边界供应商甲", 9101, "2026-12", 1, 1, "镇江嘉创", 3, "400");
        Map<String, Object> stale = body("调价退回", false, List.of(item("SA-2612-G11", 1, 2)));
        Map<String, Object> stalePv = data(postAs(owner, PREVIEW, stale));
        assertThat(stalePv).containsEntry("blockedCount", 1);
        String skip = postAs(owner, BATCH, stale);
        assertThat(data(skip)).containsEntry("result", "ALL_SKIPPED");
        assertThat(firstUnit(skip)).containsEntry("blockCode", "SNAPSHOT_MISMATCH")
                .containsEntry("blockMessage", "快照不匹配：申请状态或版本号已变化，请重新预检");
        assertThat(statusOf(9311)).isEqualTo(1);
        Map<String, Object> fresh = body("调价退回", false, List.of(item("SA-2612-G11", 1, 1)));
        String ok = postAs(owner, BATCH, fresh);
        assertThat(data(ok)).containsEntry("result", "ALL_SUCCESS");
        assertThat(statusOf(9311)).isEqualTo(6);
    }

    @Test
    void nonOwnerRejectedAndInvisibleProjectFoldsToNotFound() {
        insertApply(9321, "SA-2612-G21", 9101, "边界供应商甲", 9101, "2026-12", 1, 1, "镇江嘉创", 3, "400");
        String otherBiz = roleSession("br_guard_other", "business", "[\"act:settle.reject\",\"act:project.tab.all\"]");
        String denied = postAs(otherBiz, PREVIEW, body("调价退回", false, List.of(item("SA-2612-G21"))));
        assertThat(code(denied)).isEqualTo("STL-0076");
        assertThat(code(postAs(otherBiz, BATCH, body("调价退回", false, List.of(item("SA-2612-G21"))))))
                .isEqualTo("STL-0076");
        String supplier = supplierRoleSession("br_guard_sup", "边界供应商号", 9101,
                "[\"act:settle.reject\"]");
        assertThat(code(postAs(supplier, BATCH, body("调价退回", false, List.of(item("SA-2612-G21"))))))
                .isEqualTo("STL-0076");
        String pm = roleSession("br_guard_pm", "pm", "[\"act:settle.reject\"]");
        jdbc.update("update sys_role set data_scope = 5 where role_key = 'chain_br_guard_pm'");
        String invisible = postAs(pm, PREVIEW, body("调价退回", false, List.of(item("SA-2612-G21"))));
        assertThat(code(invisible)).isEqualTo("OK");
        assertThat(data(invisible)).containsEntry("blockedCount", 1);
        assertThat(firstUnit(invisible)).containsEntry("blockCode", "NOT_FOUND");
        assertThat(statusOf(9321)).isEqualTo(1);
        assertThat(stepCount(9321)).isZero();
        Map<String, Object> adminPv = data(post(PREVIEW,
                body("调价退回", false, List.of(item("SA-2612-G21")))));
        assertThat(adminPv).containsEntry("reversibleCount", 1);
        assertThat(code(post(BATCH, body("调价退回", false, List.of(item("SA-2612-G21"))))))
                .isEqualTo("OK");
        assertThat(statusOf(9321)).isEqualTo(6);
    }

    @Test
    void existingSingleNodeRejectContractUnchanged() {
        insertApply(9331, "SA-2612-G31", 9101, "边界供应商甲", 9101, "2026-12", 1, 1, "镇江嘉创", 3, "400");
        String out = postAs(owner, "/api/settle/reject", Map.of("id", "SA-2612-G31", "note", "常规驳回"));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(statusOf(9331)).isEqualTo(6);
        assertThat(jdbc.queryForObject("select version from settle_apply where id = 9331", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("select node from settle_apply_step where apply_id = 9331",
                String.class)).isEqualTo("商务审批");
    }

    private int statusOf(long id) {
        return jdbc.queryForObject("select status from settle_apply where id = ?", Integer.class, id);
    }

    private int stepCount(long id) {
        return jdbc.queryForObject("select count(*) from settle_apply_step where apply_id = ?",
                Integer.class, id);
    }

    private static Map<String, Object> firstUnit(String body) {
        Map<String, Object> data = JsonPath.parse(body).read("$.data");
        return ((List<Map<String, Object>>) data.get("units")).get(0);
    }

    private static Map<String, Object> byBatch(List<Map<String, Object>> units, String key) {
        return units.stream().filter(u -> key.equals(u.get("batchKey"))).findFirst().orElseThrow();
    }

    private static Map<String, Object> item(String id) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        return out;
    }

    private static Map<String, Object> item(String id, int status, int version) {
        Map<String, Object> out = item(id);
        out.put("expectedStatus", status);
        out.put("expectedVersion", version);
        return out;
    }

    private static Map<String, Object> body(String reason, boolean communicated,
            List<Map<String, Object>> items) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("reason", reason);
        out.put("communicatedWithSupplier", communicated);
        out.put("items", items);
        return out;
    }
}
