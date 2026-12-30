package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 审批控件区位置 (controlsFirst) 端到端 (任务计划 审批控件排序 §3.1 行 1/2/3/6/7/8):
 * ext 键仅 true 落 (false/缺省省略 → 存量行零迁移) / 读口折出 (缺键折 false) / 保存口
 * 两闸 (纯自定义型没有字段组可越 / 控件区空无可移) / controls 不改时该键一并忽略。
 * 组件绑定载体 = 自定义行绑 leave (字段组走能力表, DB 不存), 不起发起链。
 */
class ApprovalCtrlOrderFlowTest extends PersonnelFlowTestSupport {

    private static final String LIST_PATH = "/api/approval/customtype";
    private static final String SAVE_PATH = "/api/approval/customtype/save";
    /** 本类建行名前缀 (清尾按前缀收窄, 不扫别类行与 2100 预设行) */
    private static final String NAME_PREFIX = "控件排序";

    @AfterEach
    void cleanOwnRows() {
        jdbc.update("delete from hros_approval_custom_type where name like ?", NAME_PREFIX + "%");
    }

    @Test
    @DisplayName("存量行缺键: 保存不带 controlsFirst → 读回 false 且 ext 不含该键")
    void missingKeyFoldsFalse() {
        String saved = post(SAVE_PATH, Map.of("name", NAME_PREFIX + "存量",
                "controls", List.of("note", "text"),
                "meta", Map.of("note", Map.of("content", "存量行没有位置键"))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        assertThat(rowOf(NAME_PREFIX + "存量").get("controlsFirst")).isEqualTo(false);
        assertThat(extOf(formType)).doesNotContain("controlsFirst");
    }

    @Test
    @DisplayName("带组件 + 有控件 + controlsFirst=true: ext 落键, 读回 true")
    void trueWritesKey() {
        String saved = post(SAVE_PATH, Map.of("name", NAME_PREFIX + "置顶",
                "component", "leave",
                "controls", List.of("note"),
                "meta", Map.of("note", Map.of("content", "字段组之前的说明")),
                "controlsFirst", true));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        assertThat(rowOf(NAME_PREFIX + "置顶").get("controlsFirst")).isEqualTo(true);
        assertThat(extOf(formType)).contains("\"controlsFirst\":true");
    }

    @Test
    @DisplayName("controlsFirst=false: 不写键, 形状与存量行一致")
    void falseOmitsKey() {
        String saved = post(SAVE_PATH, Map.of("name", NAME_PREFIX + "显式否",
                "component", "leave",
                "controls", List.of("text"),
                "controlsFirst", false));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        assertThat(rowOf(NAME_PREFIX + "显式否").get("controlsFirst")).isEqualTo(false);
        assertThat(extOf(formType)).doesNotContain("controlsFirst");
    }

    @Test
    @DisplayName("✗ 纯自定义型 + controlsFirst=true: APR-1099 没有业务字段组, 零落库")
    void noComponentRejected() {
        String rejected = post(SAVE_PATH, Map.of("name", NAME_PREFIX + "无组件",
                "controls", List.of("text"), "controlsFirst", true));
        assertThat(code(rejected)).isEqualTo("APR-1099");
        assertThat(rejected).contains("没有业务字段组");
        assertThat(jdbc.queryForObject(
                "select count(*) from hros_approval_custom_type where name = ?", Integer.class,
                NAME_PREFIX + "无组件")).isZero();
    }

    @Test
    @DisplayName("✗ 有组件 + controls 空 + controlsFirst=true: APR-1099 还没有控件")
    void emptyControlsRejected() {
        String rejected = post(SAVE_PATH, Map.of("name", NAME_PREFIX + "空控件",
                "component", "leave", "controls", List.of(), "controlsFirst", true));
        assertThat(code(rejected)).isEqualTo("APR-1099");
        assertThat(rejected).contains("还没有控件");
        assertThat(jdbc.queryForObject(
                "select count(*) from hros_approval_custom_type where name = ?", Integer.class,
                NAME_PREFIX + "空控件")).isZero();
    }

    @Test
    @DisplayName("controls 不改 (null): controlsFirst 一并忽略 (true 不落键 / false 不抹键)")
    void ignoredWhenControlsNull() {
        // 方向一: 无键模板 + true → 不写键 (表单不动则该键 ignored)
        String plain = post(SAVE_PATH, Map.of("name", NAME_PREFIX + "不动表单",
                "component", "leave", "controls", List.of("text")));
        assertThat(code(plain)).isEqualTo("OK");
        int plainType = Integer.parseInt(dataValue(plain, "formType"));
        String before = extOf(plainType);
        assertThat(code(post(SAVE_PATH, Map.of("id", dataValue(plain, "id"),
                "name", NAME_PREFIX + "不动表单", "controlsFirst", true)))).isEqualTo("OK");
        assertThat(extOf(plainType)).isEqualTo(before).doesNotContain("controlsFirst");
        assertThat(rowOf(NAME_PREFIX + "不动表单").get("controlsFirst")).isEqualTo(false);

        // 方向二: 已落键模板 + false → 不抹键 (忽略 ≠ 落 false)
        String first = post(SAVE_PATH, Map.of("name", NAME_PREFIX + "已置顶",
                "component", "leave", "controls", List.of("text"), "controlsFirst", true));
        assertThat(code(first)).isEqualTo("OK");
        int firstType = Integer.parseInt(dataValue(first, "formType"));
        assertThat(code(post(SAVE_PATH, Map.of("id", dataValue(first, "id"),
                "name", NAME_PREFIX + "已置顶", "controlsFirst", false)))).isEqualTo("OK");
        assertThat(extOf(firstType)).contains("\"controlsFirst\":true");
        assertThat(rowOf(NAME_PREFIX + "已置顶").get("controlsFirst")).isEqualTo(true);
    }

    /** 列表读口按名取行 (读回 = 前端可见的视图) */
    private Map<String, Object> rowOf(String name) {
        return plainRows(get(LIST_PATH)).stream()
                .filter((r) -> name.equals(r.get("name")))
                .findFirst().orElseThrow();
    }

    /** 模板行 ext 原文 (去空格后按键形断言, JSONB 序列化带空格) */
    private String extOf(int formType) {
        return jdbc.queryForObject("select ext::text from hros_approval_custom_type "
                + "where form_type = ? and deleted = false", String.class, formType)
                .replace(" ", "");
    }
}
