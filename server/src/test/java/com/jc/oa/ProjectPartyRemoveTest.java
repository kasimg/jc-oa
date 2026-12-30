package com.jc.oa;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目供应商解除挂载 (ADR-0014): 行级移除只逻辑删挂载行+区间, 业务记录与供应商档案保留;
 * 有在途结算申请也不硬拦; 原因必填; 项目日志+计价台账留痕; 移除后可再次挂入。
 */
public class ProjectPartyRemoveTest extends ProjectTestSupport {

    private final String sfx = Long.toString(System.nanoTime(), 36);
    private final long supBase = 70_000 + (Long.parseLong(sfx, 36) % 10_000) * 4;

    @Test
    void removeRequiresReasonAndMountedSupplier() {
        String code = projectWithMountedSupplier("PR-RM-1", "移除校验项目", supBase);
        String bad = post("/api/project/party-remove",
                Map.of("id", code, "sup", supCode(supBase), "reason", "  "));
        assertThat(read(bad, "$.code", String.class)).isEqualTo("PRJ-0081");
        insertSupplier(supBase + 1, "未挂载商" + sfx);
        String absent = post("/api/project/party-remove",
                Map.of("id", code, "sup", supCode(supBase + 1), "reason", "加错供应商"));
        assertThat(read(absent, "$.code", String.class)).isEqualTo("PRJ-0025");
    }

    @Test
    void removeClearsMountEvenWithUnsettledApplyAndKeepsBusinessRecords() {
        String code = projectWithMountedSupplier("PR-RM-2", "移除保留业务项目", supBase + 2);
        long pid = pidOf(code);
        long supId = supBase + 2;
        long otherSupId = supBase + 3;
        insertSupplier(otherSupId, "另一供应商" + sfx);
        String detailId = String.valueOf(comboIdOf(pid, "语音转写", "条", "标注"));
        assertThat(read(post("/api/project/party-add", Map.of("id", code, "sup", supCode(otherSupId),
                "items", List.of(Map.of("comboId", detailId, "type", "语音转写", "unit", "条",
                        "stage", "标注", "ap", 4)))), "$.code", String.class)).isEqualTo("OK");
        long applyId = insertSettleApply(pid, supId, "移除校验商" + sfx, "SA-RM-" + sfx, 1);
        insertSettleLine(applyId, Long.parseLong(detailId));
        long historyBefore = jdbc.queryForObject(
                "select count(*) from pricing_history where project_id = ? and supplier_id = ?",
                Long.class, pid, supId);

        String removed = post("/api/project/party-remove",
                Map.of("id", code, "sup", supCode(supId), "reason", "加错供应商"));
        assertThat(read(removed, "$.code", String.class)).as(removed).isEqualTo("OK");
        assertThat(list(removed, "$.data.parties[*].sup")).containsExactly(supCode(otherSupId));
        assertRetainedRecords(pid, supId, otherSupId, applyId);
        assertHistoryAndLog(pid, supId, historyBefore);

        String readd = post("/api/project/party-add", Map.of("id", code, "sup", supCode(supId),
                "items", List.of(Map.of("comboId", detailId, "type", "语音转写", "unit", "条",
                        "stage", "标注", "ap", 6))));
        assertThat(read(readd, "$.code", String.class)).as(readd).isEqualTo("OK");
    }

    @Test
    void removeUnpricedMountStillRecordsRemovalEvent() {
        String code = "PR-RM-3";
        long supId = supBase + 4;
        insertProject(code, "移除价未定项目" + sfx, 1, null);
        insertSupplier(supId, "移除校验商" + sfx);
        long pid = pidOf(code);
        insertSelfItem(pid, "语音转写", "条", "标注");
        Map<String, Object> item = new HashMap<>();
        item.put("comboId", String.valueOf(comboIdOf(pid, "语音转写", "条", "标注")));
        item.put("type", "语音转写");
        item.put("unit", "条");
        item.put("stage", "标注");
        item.put("ap", null);
        String added = post("/api/project/party-add",
                Map.of("id", code, "sup", supCode(supId), "items", List.of(item)));
        assertThat(read(added, "$.code", String.class)).as(added).isEqualTo("OK");
        String removed = post("/api/project/party-remove",
                Map.of("id", code, "sup", supCode(supId), "reason", "价未定移除"));
        assertThat(read(removed, "$.code", String.class)).as(removed).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from pricing_history where project_id = ? "
                + "and supplier_id = ? and entry_kind = 'supplier_removed' and change_reason = '价未定移除'",
                Long.class, pid, supId)).isEqualTo(1L);
    }

    private void assertRetainedRecords(long pid, long supId, long otherSupId, long applyId) {
        assertThat(jdbc.queryForObject("select count(*) from prj_pricing where project_id = ? "
                + "and supplier_id = ? and deleted = true", Long.class, pid, supId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from prj_pricing where project_id = ? "
                + "and supplier_id = ? and deleted = false", Long.class, pid, otherSupId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select deleted from settle_apply where id = ?",
                Boolean.class, applyId)).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from sup_supplier where id = ? and deleted = false",
                Long.class, supId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select deleted from prj_pricing where project_id = ? "
                + "and supplier_id is null and deleted = false limit 1", Boolean.class, pid)).isFalse();
    }

    private void assertHistoryAndLog(long pid, long supId, long historyBefore) {
        assertThat(jdbc.queryForObject("select count(*) from prj_change_log where project_id = ? "
                + "and action = '移除供应商' and detail like ?", Long.class, pid,
                "%移除校验商" + sfx + "%1 条%加错供应商%")).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from pricing_history where project_id = ? "
                + "and supplier_id = ? and entry_kind = 'price_change' and price_before = 10 "
                + "and price_after is null and change_reason = '加错供应商'", Long.class, pid, supId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from pricing_history where project_id = ? "
                + "and supplier_id = ? and entry_kind = 'supplier_removed' and change_reason = '加错供应商'",
                Long.class, pid, supId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from pricing_history where project_id = ? "
                + "and supplier_id = ?", Long.class, pid, supId)).isGreaterThan(historyBefore);
    }

    private String projectWithMountedSupplier(String code, String name, long supId) {
        insertProject(code, name + sfx, 1, null);
        insertSupplier(supId, "移除校验商" + sfx);
        long pid = pidOf(code);
        insertSelfItem(pid, "语音转写", "条", "标注");
        String detailId = String.valueOf(comboIdOf(pid, "语音转写", "条", "标注"));
        String added = post("/api/project/party-add", Map.of("id", code, "sup", supCode(supId),
                "items", List.of(Map.of("comboId", detailId, "type", "语音转写", "unit", "条",
                        "stage", "标注", "ap", 10))));
        assertThat(read(added, "$.code", String.class)).as(added).isEqualTo("OK");
        return code;
    }

    private static String supCode(long supId) {
        return "S-" + String.format("%04d", supId);
    }

    private long pidOf(String code) {
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }

    private long insertSettleApply(long pid, long supId, String supName, String code, int status) {
        jdbc.update("insert into settle_apply (code, project_id, project_name, supplier_id, supplier_name, period, "
                + "pay_month, pay_way, payer_id, payer_name, status, amount_total, bonus_total, initiator_name, deleted) "
                + "values (?, ?, '测试项目', ?, ?, '2026-12', '2026-12', 3, 1, '镇江嘉创', ?, 100, 0, '管理员', false)",
                code, pid, supId, supName, status);
        return jdbc.queryForObject("select id from settle_apply where code = ?", Long.class, code);
    }

    private void insertSettleLine(long applyId, long comboId) {
        jdbc.update("insert into settle_apply_line (apply_id, combination_row_id, data_type, unit, qty, price, "
                + "amount, bonus, deleted) values (?, ?, '语音转写', '条', 10, 10, 100, 0, false)",
                applyId, comboId);
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> list(String json, String path) {
        return read(json, path, List.class);
    }
}
