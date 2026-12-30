package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * FA4 存储刀验收 (设计稿 field-acl-registry §3.3): 角色×字段三态覆盖行进 sys_field_data + 读写端点。
 *
 * <p>覆盖面: 写校验 (未登记字段/非法态值拒写, SYS-0112/0113) + 三层逐级回落 (覆盖行生效 →
 * 删覆盖行回落基线默认 → 基线行删回落登记默认) + R1 翻案钉 (money 短路已废: 财务配 HIDE
 * 金额即隐, source=override)。判定语义 (层序/掩码双向) 在
 * {@code MaskParityTest} 直测, 本类走真 HTTP 钉端点形状与行生命周期。</p>
 */
public class SysadminFieldAclWriteTest extends SysadminTestSupport {

    private static final String BASE_PM_ROW = "sysadmin.field_acl_base.pm";

    @Test
    void saveGuardsRegistryMembershipAndModeValue() throws Exception {
        postJson("/api/sysadmin/role-create", Map.of("code", "qa_fa", "name", "FA4 校验档", "base", "employee"));
        // 角色不存在
        assertThat(postJson("/api/sysadmin/role-field-acl",
                Map.of("code", "no_such", "fields", Map.of())).path("code").asText()).isEqualTo("SYS-0107");
        assertThat(getJson("/api/sysadmin/role-field-acl?code=no_such").path("code").asText()).isEqualTo("SYS-0107");
        // 未登记拒写: field 不在登记簿 / readKey 不在登记簿 / 键缺分隔符 (readKey 不可辨)
        assertThat(postJson("/api/sysadmin/role-field-acl",
                Map.of("code", "qa_fa", "fields", Map.of("customers.nope", "VISIBLE"))).path("code").asText())
                .isEqualTo("SYS-0112");
        assertThat(postJson("/api/sysadmin/role-field-acl",
                Map.of("code", "qa_fa", "fields", Map.of("nosuch.amount", "HIDE"))).path("code").asText())
                .isEqualTo("SYS-0112");
        assertThat(postJson("/api/sysadmin/role-field-acl",
                Map.of("code", "qa_fa", "fields", Map.of("customersname", "HIDE"))).path("code").asText())
                .isEqualTo("SYS-0112");
        // 非法态值拒写
        assertThat(postJson("/api/sysadmin/role-field-acl",
                Map.of("code", "qa_fa", "fields", Map.of("customers.name", "GONE"))).path("code").asText())
                .isEqualTo("SYS-0113");
    }

    @Test
    void overrideRowLifeCycleFallsBackLayerByLayer() throws Exception {
        postJson("/api/sysadmin/role-create", Map.of("code", "qa_fb", "name", "FA4 回落档", "base", "pm"));
        // 基线层现值 (V45 pm seed 行): short=VISIBLE/baseline, name 无条目=MASK/registered
        JsonNode view = getJson("/api/sysadmin/role-field-acl?code=qa_fb");
        assertThat(stateOf(view, "customers", "short")).isEqualTo("VISIBLE");
        assertThat(sourceOf(view, "customers", "short")).isEqualTo("baseline");
        assertThat(stateOf(view, "customers", "name")).isEqualTo("MASK");
        assertThat(sourceOf(view, "customers", "name")).isEqualTo("registered");
        assertThat(sourceOf(view, "projects", "ap")).isEqualTo("baseline");
        // 覆盖行生效: short 收权成 HIDE; 无条目字段不继承 (name/ap 不动); override 段回原文条目
        JsonNode saved = postJson("/api/sysadmin/role-field-acl", Map.of("code", "qa_fb",
                "fields", Map.of("customers.short", "HIDE")));
        assertThat(stateOf(saved, "customers", "short")).isEqualTo("HIDE");
        assertThat(sourceOf(saved, "customers", "short")).isEqualTo("override");
        assertThat(stateOf(saved, "projects", "ap")).isEqualTo("VISIBLE");
        assertThat(sourceOf(saved, "projects", "ap")).isEqualTo("baseline");
        assertThat(saved.path("override").toString()).contains("customers.short");
        // 删覆盖行 (空表保存) → 回落基线默认
        JsonNode fallen = postJson("/api/sysadmin/role-field-acl",
                Map.of("code", "qa_fb", "fields", Map.of()));
        assertThat(stateOf(fallen, "customers", "short")).isEqualTo("VISIBLE");
        assertThat(sourceOf(fallen, "customers", "short")).isEqualTo("baseline");
        assertThat(fallen.path("override").isEmpty()).isTrue();
        // 基线行删 → 回落登记默认 (MASK); 测内删测内还原, 不脏同 JVM 后续用例
        try {
            jdbc.update("delete from sys_field_data where biz_object = ?", BASE_PM_ROW);
            JsonNode registered = getJson("/api/sysadmin/role-field-acl?code=qa_fb");
            assertThat(stateOf(registered, "customers", "short")).isEqualTo("MASK");
            assertThat(sourceOf(registered, "customers", "short")).isEqualTo("registered");
        } finally {
            jdbc.update("""
                    insert into sys_field_data (biz_object, biz_id, data)
                    values (?, 0, '{"fields":{"projects.ap":"VISIBLE","customers.short":"VISIBLE"}}'::jsonb)
                    on conflict (biz_object, biz_id) do nothing
                    """, BASE_PM_ROW);
        }
    }

    @Test
    void overrideHitsMoneyKeysR1Reversed() throws Exception {
        postJson("/api/sysadmin/role-create", Map.of("code", "qa_fc", "name", "FA4 财务档", "base", "finance"));
        JsonNode saved = postJson("/api/sysadmin/role-field-acl", Map.of("code", "qa_fc",
                "fields", Map.of("bankFlows.amount", "HIDE", "customers.name", "VISIBLE")));
        // R1 翻案: money 短路已废, 财务 (money) 配 HIDE 金额即隐 —— 覆盖层赢, source=override
        assertThat(stateOf(saved, "bankFlows", "amount")).isEqualTo("HIDE");
        assertThat(sourceOf(saved, "bankFlows", "amount")).isEqualTo("override");
        // MASK 类不属金额类: 覆盖放行生效
        assertThat(stateOf(saved, "customers", "name")).isEqualTo("VISIBLE");
        assertThat(sourceOf(saved, "customers", "name")).isEqualTo("override");
        assertThat(saved.path("base").asText()).isEqualTo("finance");
        assertThat(saved.path("money").asBoolean()).isTrue();
    }

    @Test
    void overrideRowRecreateAfterDelete() throws Exception {
        // F9 回归: 覆盖行「存→删→再存」, 逻辑删行不得占 uk_sys_field_data 致重写恒 SYS-0114
        postJson("/api/sysadmin/role-create", Map.of("code", "qa_fd", "name", "FA4 重写档", "base", "employee"));
        postJson("/api/sysadmin/role-field-acl", Map.of("code", "qa_fd",
                "fields", Map.of("customers.name", "VISIBLE")));
        postJson("/api/sysadmin/role-field-acl", Map.of("code", "qa_fd", "fields", Map.of()));
        JsonNode again = postJson("/api/sysadmin/role-field-acl", Map.of("code", "qa_fd",
                "fields", Map.of("customers.name", "VISIBLE")));
        assertThat(stateOf(again, "customers", "name")).isEqualTo("VISIBLE");
        assertThat(sourceOf(again, "customers", "name")).isEqualTo("override");
        assertThat(again.path("override").toString()).contains("customers.name");
    }

    private static String stateOf(JsonNode view, String readKey, String field) {
        return rowOf(view, readKey, field).path("state").asText();
    }

    private static String sourceOf(JsonNode view, String readKey, String field) {
        return rowOf(view, readKey, field).path("source").asText();
    }

    private static JsonNode rowOf(JsonNode view, String readKey, String field) {
        for (JsonNode row : view.path("fields")) {
            if (readKey.equals(row.path("readKey").asText()) && field.equals(row.path("field").asText())) {
                return row;
            }
        }
        throw new AssertionError("登记字段行缺失: " + readKey + "." + field);
    }
}
