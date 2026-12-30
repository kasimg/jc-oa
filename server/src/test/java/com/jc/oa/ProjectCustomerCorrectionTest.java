package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 换客户更正 (ticket 05): 未锁定项目可换客户, 清旧对接人、商务取交集、保留编号/负责人/助理/计价/挂载,
 * 留痕恰一次记录原客户/新客户/操作人/时间; 客户未变不产生换客户留痕。
 */
@Tag("data-safety")
class ProjectCustomerCorrectionTest extends ProjectCustomerLockSupport {

    private String createBasic(String name) {
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        return read(created, "$.data.id", String.class);
    }

    private Map<String, Object> switchBody(String code, String name, String customer) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("customer", customer);
        body.put("started", "2026-09-01");
        return body;
    }

    private int logCount(String code) {
        return jdbc.queryForObject("select count(*) from prj_change_log c join prj_project p on p.id = c.project_id "
                + "where p.code = ?", Integer.class, code);
    }

    private int historyCount(String code) {
        return jdbc.queryForObject("select count(*) from pricing_history where project_id = ?",
                Integer.class, pidOf(code));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> lastLog(Map<String, Object> row) {
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        return logs.get(logs.size() - 1);
    }

    @Test
    @DisplayName("换客户: 清旧对接人、商务取交集、保留编号/负责人/助理/计价/挂载, 记录一次原客户与新客户")
    void switchCustomerClearsContactsIntersectsBizOwnersAndPreservesData() {
        long poolId = Long.parseLong(pool);
        long oldContact = insertContact(poolId, "旧对接人" + sfx);
        long targetId = upsertCustomer("PCC1-" + sfx, "更正目标客户甲", "周颖,钱七");
        personnelAssistantPool("孙晓");
        String name = "换客户保留项目" + sfx;
        String code = createBasic(name);
        String detailId = String.valueOf(jdbc.queryForObject("select id from prj_pricing where project_id = ? "
                + "and supplier_id is null and deleted = false order by id limit 1", Long.class, pidOf(code)));
        Map<String, Object> init = switchBody(code, name, pool);
        init.put("pms", List.of("沈枭雄", "赵一凡"));
        init.put("bizOwners", List.of("林川", "周颖"));
        init.put("assistants", List.of("孙晓"));
        init.put("customerContacts", List.of(String.valueOf(oldContact)));
        assertThat(read(post("/api/project/update", init), "$.code", String.class)).isEqualTo("OK");

        long supId = 8910;
        insertSupplier(supId, "换客户挂载商" + sfx);
        String mounted = post("/api/project/party-add", Map.of("id", code, "sup", String.format("S-%04d", supId),
                "items", List.of(Map.of("comboId", detailId, "type", "语音转写", "unit", "条",
                        "stage", stage, "ap", 3))));
        assertThat(read(mounted, "$.code", String.class)).as(mounted).isEqualTo("OK");

        Map<String, Object> before = rowOf(code);
        Object pricingBefore = before.get("pricingRows");
        Object partiesBefore = before.get("parties");
        int logsBefore = logCount(code);
        int historyBefore = historyCount(code);

        String moved = post("/api/project/update", switchBody(code, name, String.valueOf(targetId)));
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
        assertSwitchedPreserved(code, name, targetId, pricingBefore, partiesBefore, historyBefore, logsBefore);
    }

    private void assertSwitchedPreserved(String code, String name, long targetId, Object pricingBefore,
            Object partiesBefore, int historyBefore, int logsBefore) {
        Map<String, Object> after = rowOf(code);
        assertThat(after).containsEntry("id", code).containsEntry("name", name)
                .containsEntry("customer", String.valueOf(targetId))
                .containsEntry("pms", List.of("沈枭雄", "赵一凡")).containsEntry("pm", "沈枭雄")
                .containsEntry("assistants", List.of("孙晓")).containsEntry("bizOwners", List.of("周颖"));
        assertThat((List<?>) after.get("customerContacts")).isEmpty();
        assertThat(after.get("pricingRows")).isEqualTo(pricingBefore);
        assertThat(after.get("parties")).isEqualTo(partiesBefore);
        assertThat(historyCount(code)).isEqualTo(historyBefore);
        assertThat(logCount(code)).isEqualTo(logsBefore + 1);
        Map<String, Object> last = lastLog(after);
        assertThat(last.get("act")).isEqualTo("维护项目信息");
        assertThat(last.get("who")).isEqualTo(SMOKE_NAME);
        assertThat(String.valueOf(last.get("at"))).isNotBlank();
        assertThat(String.valueOf(last.get("detail")))
                .contains("客户：项目域夹具客户 → 更正目标客户甲");
        Map<String, Object> logRow = jdbc.queryForMap("select old_value, new_value, created_by from prj_change_log "
                + "where project_id = ? and action = '维护项目信息' order by id desc limit 1", pidOf(code));
        assertThat(logRow).containsEntry("old_value", "项目域夹具客户")
                .containsEntry("new_value", "更正目标客户甲").containsEntry("created_by", smokeUserId);
    }

    @Test
    @DisplayName("换客户后可重选新客户对接人; 旧客户对接人拒收且原数据与日志不变")
    @SuppressWarnings("unchecked")
    void switchAllowsNewCustomerContactAndRejectsOldContact() {
        long poolId = Long.parseLong(pool);
        long oldContact = insertContact(poolId, "旧对接人乙" + sfx);
        long targetId = upsertCustomer("PCC2-" + sfx, "更正目标客户乙", "林川,周颖");
        long newContact = insertContact(targetId, "新对接人乙" + sfx);

        String name = "换客户对接人项目" + sfx;
        String code = createBasic(name);
        Map<String, Object> init = switchBody(code, name, pool);
        init.put("customerContacts", List.of(String.valueOf(oldContact)));
        assertThat(read(post("/api/project/update", init), "$.code", String.class)).isEqualTo("OK");

        Map<String, Object> move = switchBody(code, name, String.valueOf(targetId));
        move.put("customerContacts", List.of(String.valueOf(newContact)));
        assertThat(read(post("/api/project/update", move), "$.code", String.class)).isEqualTo("OK");
        List<Map<String, Object>> contacts = (List<Map<String, Object>>) rowOf(code).get("customerContacts");
        assertThat(contacts).hasSize(1);
        assertThat(contacts.get(0).get("name")).isEqualTo("新对接人乙" + sfx);

        String other = "换客户旧对接拒收" + sfx;
        String code2 = createBasic(other);
        Map<String, Object> init2 = switchBody(code2, other, pool);
        init2.put("customerContacts", List.of(String.valueOf(oldContact)));
        assertThat(read(post("/api/project/update", init2), "$.code", String.class)).isEqualTo("OK");
        Map<String, Object> before = rowOf(code2);
        int logsBefore = logCount(code2);
        Map<String, Object> bad = switchBody(code2, other, String.valueOf(targetId));
        bad.put("customerContacts", List.of(String.valueOf(oldContact)));
        String rejected = post("/api/project/update", bad);
        assertThat(read(rejected, "$.code", String.class)).as(rejected).isEqualTo("PRJ-0039");
        assertThat(logCount(code2)).isEqualTo(logsBefore);
        Map<String, Object> after = rowOf(code2);
        assertThat(after).containsEntry("customer", pool);
        assertThat(after.get("customerContacts")).isEqualTo(before.get("customerContacts"));
        assertThat((List<?>) after.get("customerContacts")).hasSize(1);
    }

    @Test
    @DisplayName("客户未变: 仍可维护其他字段与对接人, 不产生换客户留痕")
    void unchangedCustomerMaintenanceKeepsTrailAndContacts() {
        long poolId = Long.parseLong(pool);
        long contact = insertContact(poolId, "同客户对接人" + sfx);
        String name = "客户不变维护项目" + sfx;
        String code = createBasic(name);
        Map<String, Object> init = switchBody(code, name, pool);
        init.put("customerContacts", List.of(String.valueOf(contact)));
        assertThat(read(post("/api/project/update", init), "$.code", String.class)).isEqualTo("OK");
        int logsBefore = logCount(code);

        Map<String, Object> same = switchBody(code, "客户不变改名" + sfx, pool);
        same.put("pms", List.of("沈枭雄", "赵一凡"));
        String saved = post("/api/project/update", same);
        assertThat(read(saved, "$.code", String.class)).as(saved).isEqualTo("OK");
        assertThat(logCount(code)).isEqualTo(logsBefore + 1);
        Map<String, Object> row = rowOf(code);
        assertThat(row).containsEntry("name", "客户不变改名" + sfx)
                .containsEntry("customer", pool).containsEntry("bizOwners", List.of("林川"))
                .containsEntry("pms", List.of("沈枭雄", "赵一凡"));
        assertThat((List<?>) row.get("customerContacts")).hasSize(1);
        assertThat(String.valueOf(lastLog(row).get("detail"))).doesNotContain("客户：");
    }
}
