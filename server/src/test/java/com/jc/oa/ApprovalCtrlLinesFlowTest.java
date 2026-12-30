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
 * lines 明细控件端到端 (段 B 拆类保 300 行闸; 夹具/辅助与 ApprovalCtrlNewTypesFlowTest
 * 同构): 类型保存口 children 闸与互斥闸 → 发起口行结构/行内必填/行内附件 → 服务端权威
 * 快照形状 (ext.lines 行对象 / 行内附件行对象自持 / 合计落 amount 列)。
 */
class ApprovalCtrlLinesFlowTest extends PersonnelFlowTestSupport {

    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";

    @BeforeEach
    void seedRefRows() {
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
    void cleanSegB() {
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
    @DisplayName("lines 保存闸: children 必配/白名单/同实例 key 唯一/金额互斥/子字典须绑类型")
    void linesSaveGates() {
        assertThat(post(SAVE_PATH, Map.of("name", "明细无子控件",
                "controls", List.of("lines"),
                "meta", Map.of("lines", Map.of("children", List.of())))))
                .contains("须至少配置一个子控件");
        assertThat(post(SAVE_PATH, Map.of("name", "明细未知子控件",
                "controls", List.of("lines"),
                "meta", Map.of("lines", Map.of("children", List.of(Map.of("t", "ghost")))))))
                .contains("含未知子控件");
        // 同实例 key 重复 = 拒 (两个裸 text 是同一实例; 同型两列走 text / text#2)
        assertThat(post(SAVE_PATH, Map.of("name", "明细子控件重复",
                "controls", List.of("lines"),
                "meta", Map.of("lines", Map.of("children",
                        List.of(Map.of("t", "text"), Map.of("t", "text")))))))
                .contains("的子控件「单行输入」重复");
        assertThat(post(SAVE_PATH, saveWithChildren("明细实例 key 重复", List.of(
                Map.of("t", "text", "name", "品名"),
                Map.of("t", "text#2", "name", "备注"),
                Map.of("t", "text#2", "name", "备注")))))
                .contains("的子控件「备注」重复");
        assertThat(post(SAVE_PATH, Map.of("name", "金额互斥",
                "controls", List.of("amount", "lines"),
                "meta", Map.of("lines", Map.of("children", List.of(Map.of("t", "amount")))))))
                .contains("不能再放金额控件");
        assertThat(post(SAVE_PATH, Map.of("name", "明细字典子控件未绑类型",
                "controls", List.of("lines"),
                "meta", Map.of("lines", Map.of("children", List.of(Map.of("t", "dictPick")))))))
                .contains("字典单选控件须绑定字典类型");
    }

    @Test
    @DisplayName("lines 同型两列: 保存实例 key → 发起按实例 key 落行 → cols/rows 精确快照")
    void linesSameTypeColumnsRoundTrip() {
        String saved = post(SAVE_PATH, saveWithChildren("同型两列明细", List.of(
                Map.of("t", "text", "name", "品名", "required", true),
                Map.of("t", "text#2", "name", "备注", "required", false))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        String applied = post(APPLY_PATH, withExt(base(formType),
                "{\"lines\":[{\"k\":\"lines\",\"rows\":[{\"text\":\"甲\",\"text#2\":\"乙\"}]}]}"));
        assertThat(code(applied)).as(applied).isEqualTo("OK");
        assertThat(extOf(applied))
                .contains("\"cols\":[{\"n\":\"品名\",\"t\":\"text\"},{\"n\":\"备注\",\"t\":\"text#2\"}]")
                .contains("\"rows\":[{\"text\":\"甲\",\"text#2\":\"乙\"}]");
    }

    @Test
    @DisplayName("lines 子件实例 key 形状闸: 非规范序号/超上限/单例三件续例 = 拒")
    void linesChildInstanceKeyGates() {
        assertThat(post(SAVE_PATH, saveWithChildren("序号非规范", List.of(
                Map.of("t", "text"), Map.of("t", "text#02")))))
                .contains("含未知子控件 text#02");
        assertThat(post(SAVE_PATH, saveWithChildren("序号超上限", List.of(
                Map.of("t", "text"), Map.of("t", "text#100")))))
                .contains("含未知子控件 text#100");
        assertThat(post(SAVE_PATH, saveWithChildren("金额列续例", List.of(
                Map.of("t", "amount"), Map.of("t", "amount#2")))))
                .contains("「金额」列仅可配置一列");
        assertThat(post(SAVE_PATH, saveWithChildren("资产列续例", List.of(
                Map.of("t", "asset"), Map.of("t", "asset#2")))))
                .contains("「资产」列仅可配置一列");
        assertThat(post(SAVE_PATH, saveWithChildren("数量列续例", List.of(
                Map.of("t", "number"), Map.of("t", "number#2")))))
                .contains("「数字」列仅可配置一列");
    }

    @Test
    @DisplayName("lines 两列发起闸: 未知实例拒 / 行内必填按实例 key")
    void linesInstanceKeyApplyGates() {
        String saved = post(SAVE_PATH, saveWithChildren("两列必填明细", List.of(
                Map.of("t", "text", "name", "品名", "required", true),
                Map.of("t", "text#2", "name", "备注", "required", true))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));
        rejectContains(formType, "{\"lines\":[{\"k\":\"lines\",\"rows\":["
                + "{\"text\":\"甲\",\"text#3\":\"乙\"}]}]}", "含未知子控件 text#3");
        rejectContains(formType, "{\"lines\":[{\"k\":\"lines\",\"rows\":["
                + "{\"text\":\"甲\"}]}]}", "第 1 行的「备注」未填写");
    }

    @Test
    @DisplayName("lines 续例仍按类型分派格式闸: textarea#2 上限 2000 / date#2 日期 / dictPick#2 绑字典")
    void linesRepeatableChildTypeGates() {
        String saved = post(SAVE_PATH, saveWithChildren("续例格式闸", List.of(
                Map.of("t", "textarea", "name", "说明"),
                Map.of("t", "textarea#2", "name", "备注"),
                Map.of("t", "date", "name", "日期"),
                Map.of("t", "date#2", "name", "截止"),
                Map.of("t", "dictPick#2", "name", "费用类别", "dictType", "expense_type"))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        String longText = post(APPLY_PATH, withExt(base(formType),
                "{\"lines\":[{\"k\":\"lines\",\"rows\":[{\"textarea#2\":\""
                        + "x".repeat(500) + "\",\"date#2\":\"2026-02-01\","
                        + "\"dictPick#2\":\"项目费用\"}]}]}"));
        assertThat(code(longText)).as("续例按类型分派而非默认 200/字典档").isEqualTo("OK");
        rejectContains(formType, "{\"lines\":[{\"k\":\"lines\",\"rows\":["
                + "{\"date#2\":\"2026-13-40\"}]}]}", "须为合法日期");
    }

    @Test
    @DisplayName("lines 发起闸 + 快照: 行结构/行内必填/数字闸; 合计权威落 amount 列")
    void linesApplyGatesAndSnapshot() {
        String saved = post(SAVE_PATH, Map.of("name", "费用明细",
                "controls", List.of("lines"),
                "meta", Map.of("lines", Map.of("name", "费用明细", "children", List.of(
                        Map.of("t", "text", "name", "品名", "required", true),
                        Map.of("t", "amount", "name", "金额", "required", true))))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        rejectContains(formType, "{\"lines\":[{\"k\":\"lines\",\"rows\":[]}]}",
                "须至少填写一行明细");
        rejectContains(formType, "{\"lines\":[{\"k\":\"lines\",\"rows\":["
                + "{\"amount\":\"10\"}]}]}", "第 1 行的「品名」未填写");
        rejectContains(formType, "{\"lines\":[{\"k\":\"lines\",\"rows\":["
                + "{\"text\":\"甲\",\"amount\":\"abc\"}]}]}", "须填写数字");
        rejectContains(formType, "{\"lines\":[{\"k\":\"lines\",\"rows\":["
                + "{\"text\":\"甲\",\"ghost\":\"1\"}]}]}", "含未知子控件");
        // 顶层金额闸: lines 金额列放行 req.amount, 合计权威覆盖
        String applied = post(APPLY_PATH, body(withExt(base(formType),
                "{\"lines\":[{\"k\":\"lines\",\"rows\":["
                        + "{\"text\":\"甲\",\"amount\":\"12.50\"},"
                        + "{\"text\":\"乙\",\"amount\":\"7.50\"}]}]}"),
                Map.of("amount", 999)));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        assertThat(jdbc.queryForObject(
                "select amount from hros_approval_form where id = ?", String.class, formId))
                .isEqualTo("20.00");
        // n/cols 服务端权威进快照 (改名删列不影响已交单显示), 行对象按 children 序
        assertThat(extOf(applied)).contains("\"lines\":[{\"k\":\"lines\",\"n\":\"费用明细\"")
                .contains("\"cols\":[{\"n\":\"品名\",\"t\":\"text\"},{\"n\":\"金额\",\"t\":\"amount\"}]")
                .contains("\"rows\":[{\"text\":\"甲\",\"amount\":\"12.50\"}")
                .contains("{\"text\":\"乙\",\"amount\":\"7.50\"}");
    }

    @Test
    @DisplayName("lines 行内附件: path 闸 + 必填闸 + 行对象内自持 (不进整单 attachments)")
    void linesRowAttach() {
        String saved = post(SAVE_PATH, Map.of("name", "明细带附件列",
                "controls", List.of("lines"),
                "meta", Map.of("lines", Map.of("children", List.of(
                        Map.of("t", "text", "name", "品名", "required", true),
                        Map.of("t", "attach", "name", "票据", "required", true))))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));
        rejectContains(formType, "{\"lines\":[{\"k\":\"lines\",\"rows\":[{\"text\":\"甲\","
                + "\"attach\":[{\"name\":\"x.pdf\",\"path\":\"other/x.pdf\"}]}]}]}",
                "含无效附件");
        // 必填附件列留空/空数组同拒 (与文本列 TEXT_LINES_CELL_REQUIRED 同句)
        rejectContains(formType, "{\"lines\":[{\"k\":\"lines\",\"rows\":[{\"text\":\"甲\"}]}]}",
                "第 1 行的「票据」未填写");
        rejectContains(formType, "{\"lines\":[{\"k\":\"lines\",\"rows\":[{\"text\":\"甲\","
                + "\"attach\":[]}]}]}", "第 1 行的「票据」未填写");
        String applied = post(APPLY_PATH, withExt(base(formType),
                "{\"lines\":[{\"k\":\"lines\",\"rows\":[{\"text\":\"甲\","
                        + "\"attach\":[{\"name\":\"票据.pdf\",\"path\":\"approval/1.pdf\","
                        + "\"size\":10}]}]}]}"));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        String attachments = jdbc.queryForObject(
                "select coalesce(attachments::text, 'null') from hros_approval_form where id = ?",
                String.class, formId);
        // 行内附件不进整单 attachments (DB 列默认 '[]' 亦无内容)
        assertThat(attachments).doesNotContain("票据.pdf");
        assertThat(extOf(applied)).contains("\"n\":\"明细\"")
                .contains("\"cols\":[{\"n\":\"品名\",\"t\":\"text\"},{\"n\":\"票据\",\"t\":\"attach\"}]")
                .contains("\"attach\":[{\"name\":\"票据.pdf\",\"path\":\"approval/1.pdf\",\"size\":10}]");
    }

    // ---- 载荷与断言辅助 ----

    private Map<String, Object> base(int formType) {
        return Map.of(
                "formType", formType,
                "approverUserIds", List.of(selfId()),
                "reason", "段B控件冒烟",
                "startDate", "2026-02-01");
    }

    private Map<String, Object> withExt(Map<String, Object> base, String ext) {
        return body(base, Map.of("ext", ext));
    }

    /** 单 lines 控件 + children 的保存载荷 (子控件实例 key 用例共用) */
    private Map<String, Object> saveWithChildren(String name, List<Map<String, Object>> children) {
        return Map.of("name", name,
                "controls", List.of("lines"),
                "meta", Map.of("lines", Map.of("children", children)));
    }

    private Map<String, Object> body(Map<String, Object> base, Map<String, Object> extra) {
        Map<String, Object> merged = new LinkedHashMap<>(base);
        merged.putAll(extra);
        return merged;
    }

    private void rejectContains(int formType, String ext, String expected) {
        assertThat(post(APPLY_PATH, withExt(base(formType), ext))).contains(expected);
    }

    private String extOf(String applied) {
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        return jdbc.queryForObject(
                "select coalesce(ext::text, '') from hros_approval_form where id = ?",
                String.class, formId).replace(" ", "");
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}