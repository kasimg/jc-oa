package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 允许换客户的组合场景 (ticket 05): 配置计价/挂载供应商/建基地任务与历次零量日报/结算草稿
 * 均不锁, 可整单换客户并保留准备数据; 任一永久锁定条件优先拒绝.
 */
@Tag("data-safety")
class ProjectCustomerCorrectionScenarioTest extends ProjectSettlementLockSupport {

    private int logCount(String code) {
        return jdbc.queryForObject("select count(*) from prj_change_log c join prj_project p on p.id = c.project_id "
                + "where p.code = ?", Integer.class, code);
    }

    private Map<String, Object> switchBody(String code, String name, String customer) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("customer", customer);
        body.put("started", "2026-09-01");
        return body;
    }

    @Test
    @DisplayName("仅配置与准备 (计价/挂载/基地任务零量/结算草稿) 可换客户, 原准备数据保留")
    void preparedOnlyProjectCanSwitchAndKeepsSetup() {
        String code = createSettleProject("COMBO");
        String name = "PEB03-COMBO-" + sfx;
        long taskId = createBaseTask(code, "语音转写", "条", stage);
        String zero = baseTaskDaily(taskId, 770010L, "2026-01-01", 0);
        assertThat(read(zero, "$.code", String.class)).as(zero).isEqualTo("OK");
        String draft = supplierCreate(code, true);
        assertThat(read(draft, "$.code", String.class)).as(draft).isEqualTo("OK");
        assertThat(locked(code)).isFalse();
        assertThat(lockReasons(code)).isEmpty();
        Map<String, Object> before = rowOf(code);
        Object pricingBefore = before.get("pricingRows");
        int logsBefore = logCount(code);

        Map<String, Object> move = switchBody(code, name, altCustomer);
        move.put("pms", List.of("沈枭雄"));
        move.put("bizOwners", List.of("林川"));
        String moved = post("/api/project/update", move);
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
        Map<String, Object> after = rowOf(code);
        assertThat(after).containsEntry("customer", altCustomer).containsEntry("name", name)
                .containsEntry("pms", List.of("沈枭雄"));
        assertThat(after.get("pricingRows")).isEqualTo(pricingBefore);
        assertThat(logCount(code)).isEqualTo(logsBefore + 1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> logs = (List<Map<String, Object>>) after.get("logs");
        assertThat(String.valueOf(logs.get(logs.size() - 1).get("detail")))
                .contains("客户：项目域夹具客户 → 锁定测试客户乙");
        assertThat(locked(code)).isFalse();
    }

    @Test
    @DisplayName("材料齐全但出现锁定事实 (项目日报零量) 时永久锁定优先拒绝, 草稿关联不动")
    void lockFactTakesPriorityOverDraftAllowance() {
        String code = createSettleProject("PRIO");
        String name = "PEB03-PRIO-" + sfx;
        String draft = supplierCreate(code, true);
        assertThat(read(draft, "$.code", String.class)).as(draft).isEqualTo("OK");
        String daily = post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", 98, "items", List.of()));
        assertThat(read(daily, "$.code", String.class)).as(daily).isEqualTo("OK");
        assertThat(locked(code)).isTrue();
        int logsBefore = logCount(code);
        String blocked = post("/api/project/update", switchBody(code, name, altCustomer));
        assertThat(read(blocked, "$.code", String.class)).as(blocked).isEqualTo("PRJ-0079");
        assertThat(read(blocked, "$.message", String.class)).contains("已填报项目日报").contains("新建项目");
        assertThat(logCount(code)).isEqualTo(logsBefore);
        assertThat(rowOf(code)).containsEntry("customer", pool).containsEntry("name", name);
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where project_id = ?",
                Integer.class, pidOf(code))).isEqualTo(1);
    }
}
