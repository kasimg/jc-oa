package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 顶层金额控件必填闸 (2026-11-17): 金额控件默认选填, 设计器可勾必填 (meta.required 复用既有位)。
 * 发起口按勾选闸 —— 勾了必填而不带 amount 拒 (APR-1099 同族文案, 控件名上屏); 带 amount 放行;
 * 未勾必填不带 amount 照旧放行 (现有行为不回归)。明细金额列场景 amount 由行合计权威回填,
 * 闸跳过 (由 ApprovalCtrlLinesFlowTest 覆盖既有行为)。
 */
class ApprovalAmountRequiredFlowTest extends PersonnelFlowTestSupport {

    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String AMOUNT_NAME = "报销金额";

    @BeforeEach
    void cleanCustomTypes() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type >= 2000 and form_type < 9000)");
        jdbc.update("delete from hros_approval_form where form_type >= 2000 and form_type < 9000");
        // 同清 flow_def：物理删类型不留孤儿定义（V240 种子 2121 带发起范围 initiator，码位复用会先撞 APR-1094）
        jdbc.update("delete from hros_approval_flow_def where form_type >= 2000 "
                + "and form_type < 9000");
        jdbc.update("delete from hros_approval_custom_type where form_type >= 2000 "
                + "and form_type < 9000");
    }

    @AfterEach
    void cleanAfter() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type >= 2000 and form_type < 9000)");
        jdbc.update("delete from hros_approval_form where form_type >= 2000 and form_type < 9000");
        // 同清 flow_def：物理删类型不留孤儿定义（V240 种子 2121 带发起范围 initiator，码位复用会先撞 APR-1094）
        jdbc.update("delete from hros_approval_flow_def where form_type >= 2000 "
                + "and form_type < 9000");
        jdbc.update("delete from hros_approval_custom_type where form_type >= 2000 "
                + "and form_type < 9000");
    }

    @Test
    @DisplayName("金额控件勾必填 + 发起不带 amount → 拒 (APR-1099 请填写「控件名」)")
    void requiredWithoutAmountRejected() {
        int formType = saveAmountType(true);
        assertThat(post(APPLY_PATH, base(formType)))
                .contains("APR-1099")
                .contains("请填写「" + AMOUNT_NAME + "」");
    }

    @Test
    @DisplayName("金额控件勾必填 + 带 amount → 通过")
    void requiredWithAmountPasses() {
        int formType = saveAmountType(true);
        String applied = post(APPLY_PATH, withAmount(base(formType), 100));
        assertThat(code(applied)).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select amount from hros_approval_form where id = ?", String.class,
                Long.parseLong(dataValue(applied, "form.id")))).isEqualTo("100.00");
    }

    @Test
    @DisplayName("金额控件未勾必填 + 不带 amount → 通过 (默认选填不回归)")
    void optionalWithoutAmountPasses() {
        int formType = saveAmountType(false);
        assertThat(code(post(APPLY_PATH, base(formType)))).isEqualTo("OK");
    }

    // ---- 载荷辅助 (形式照 ApprovalCtrlNewTypesFlowTest) ----

    /** 存一张只启用金额控件的自定义型; required = 该控件必填勾选态; 回 formType */
    private int saveAmountType(boolean required) {
        String saved = post(SAVE_PATH, Map.of("name", "金额必填冒烟",
                "controls", List.of("amount"),
                "meta", Map.of("amount", Map.of("name", AMOUNT_NAME, "required", required))));
        assertThat(code(saved)).isEqualTo("OK");
        return Integer.parseInt(dataValue(saved, "formType"));
    }

    private Map<String, Object> base(int formType) {
        return Map.of(
                "formType", formType,
                "approverUserIds", List.of(selfId()),
                "reason", "金额闸冒烟",
                "startDate", "2026-02-01");
    }

    private Map<String, Object> withAmount(Map<String, Object> base, int amount) {
        Map<String, Object> merged = new LinkedHashMap<>(base);
        merged.put("amount", amount);
        return merged;
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}
