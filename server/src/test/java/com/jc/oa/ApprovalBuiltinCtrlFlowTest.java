package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 内置型加通用控件端到端 (内置型自定义控件刀, 例子表 §3.1): 预设行 (出差 11) 配 text 控件
 * 「同行人」→ 发起走与自定义型同一条权威化链 (必填/超长闸 + ctrls 服务端权威快照), ext
 * 为合并式 (place 等内置顶层键原样保留, ctrls 附加其上); 控件撤空后内置型回归存量透传
 * (ext 原样, 无 ctrls 键)。
 */
class ApprovalBuiltinCtrlFlowTest extends PersonnelFlowTestSupport {

    private static final int TRIP_TYPE = 11;
    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String LIST_PATH = "/api/approval/customtype";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String REASON_PREFIX = "内置型控件冒烟";

    @AfterEach
    void clean() {
        String scope = "select id from hros_approval_form where reason like '" + REASON_PREFIX + "%'";
        jdbc.update("delete from hros_approval_step where form_id in (" + scope + ")");
        jdbc.update("delete from hros_approval_form where reason like '" + REASON_PREFIX + "%'");
        jdbc.update("update hros_approval_custom_type set ext = '{\"controls\":[],\"meta\":{}}'::jsonb "
                + "where component = 'trip' and preset = true");
    }

    @Test
    @DisplayName("出差加「同行人」控件: 保存生效 → 发起落合并式快照 (place 与 ctrls 共存) → 必填/超长拒 → 撤空回归透传")
    void tripWithCompanionTextControl() {
        saveTripForm();
        assertTripFormStored();

        String applied = post(APPLY_PATH, applyBody(
                "{\"place\":\"北京\",\"ctrls\":[{\"k\":\"text\",\"v\":\"张三\"}]}"));
        assertThat(code(applied)).isEqualTo("OK");
        String ext = formExt(Long.parseLong(dataValue(applied, "form.id")));
        assertThat(ext).as("合并式: 内置顶层键与 ctrls 快照共存")
                .contains("\"place\":\"北京\"")
                .contains("{\"k\":\"text\",\"n\":\"同行人\",\"t\":\"text\",\"v\":\"张三\"}");

        assertThat(post(APPLY_PATH, applyBody("{\"place\":\"北京\"}")))
                .as("必填闸: 未填同行人").contains("请填写「同行人」");
        assertThat(post(APPLY_PATH, applyBody(
                "{\"place\":\"北京\",\"ctrls\":[{\"k\":\"text\",\"v\":\"" + "x".repeat(201) + "\"}]}")))
                .as("超长闸: text 上限 200").contains("过长");

        // 控件撤空 = 内置型回归存量透传 (ext 原样落库, 不掺 ctrls 键)
        jdbc.update("update hros_approval_custom_type set ext = '{\"controls\":[],\"meta\":{}}'::jsonb "
                + "where component = 'trip' and preset = true");
        String plain = post(APPLY_PATH, applyBody("{\"place\":\"上海\"}"));
        assertThat(code(plain)).isEqualTo("OK");
        assertThat(formExt(Long.parseLong(dataValue(plain, "form.id"))))
                .as("未配控件 = 原路径透传").isEqualTo("{\"place\":\"上海\"}");
    }

    /** 预设出差行表单保存 (列 id + 名称 + 控件清单/设置, 与设计器同口) */
    private void saveTripForm() {
        String saved = post(SAVE_PATH, Map.of(
                "id", String.valueOf(presetTripId()),
                "name", "出差",
                "controls", List.of("text"),
                "meta", Map.of("text", Map.of("name", "同行人", "required", true))));
        assertThat(code(saved)).isEqualTo("OK");
    }

    /** 列表读回: 控件清单与设置生效 (设计器刷新看到「同行人」) */
    @SuppressWarnings("unchecked")
    private void assertTripFormStored() {
        Map<String, Object> trip = plainRows(get(LIST_PATH)).stream()
                .filter((r) -> "trip".equals(r.get("component")))
                .findFirst().orElseThrow();
        assertThat(trip.get("controls")).isEqualTo(List.of("text"));
        assertThat((Map<String, Object>) ((Map<String, Object>) trip.get("meta")).get("text"))
                .containsEntry("name", "同行人")
                .containsEntry("required", true);
    }

    /** 内置型发起载荷 (出差起止都必填; 自选链兜底绕无路由 APR-1072) */
    private Map<String, Object> applyBody(String ext) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", TRIP_TYPE);
        body.put("approverUserIds", List.of(String.valueOf(selfId())));
        body.put("reason", REASON_PREFIX + "北京客户支持");
        body.put("startDate", "2026-02-01");
        body.put("endDate", "2026-02-02");
        body.put("ext", ext);
        return body;
    }

    /** 落库 ext 紧凑形 (JSONB 序列化键间带空格) */
    private String formExt(long formId) {
        return jdbc.queryForObject("select ext::text from hros_approval_form where id = ?",
                String.class, formId).replace(" ", "");
    }

    private long presetTripId() {
        return idOf("select id from hros_approval_custom_type "
                + "where component = 'trip' and preset = true and deleted = false");
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}
