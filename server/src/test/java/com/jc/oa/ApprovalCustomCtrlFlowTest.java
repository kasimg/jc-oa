package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.HashMap;

/**
 * 自定义审批通用控件端到端 (刀3 表单设计器): 类型保存带 controls+meta → 发起带 ctrls
 * → 服务端权威快照落 ext (k/n/t 服务端定, 改控件名不影响已交单) + 发起闸族 (未知控件/
 * 必填缺/杂键/数字与日期格式/note 非填写项/超长) + note 空文案保存闸。APR-1098 金额
 * 控件闸与 V172 路由/维度闸分别由 ApprovalFormFlowTest / ApprovalFlowDefFlowTest 覆盖。
 */
class ApprovalCustomCtrlFlowTest extends PersonnelFlowTestSupport {

    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";

    @BeforeEach
    @AfterEach
    void cleanCustomTypes() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type >= 2000)");
        jdbc.update("delete from hros_approval_form where form_type >= 2000");
        // 同清 flow_def：物理删类型不留孤儿定义（V240 种子 2121 带发起范围 initiator，码位复用会先撞 APR-1094）
        jdbc.update("delete from hros_approval_flow_def where form_type >= 2000");
        jdbc.update("delete from hros_approval_custom_type where form_type >= 2000");
    }

    @Test
    @DisplayName("表单设计保存 + 发起: ext 重写为服务端权威快照 (k/n/t 服务端定, 空选填不落)")
    void snapshotWrittenAndAuthoritative() {
        String saved = post(SAVE_PATH, Map.of(
                "name", "合同用印",
                "controls", List.of("amount", "text", "note", "date"),
                "meta", Map.of(
                        "text", Map.of("name", "合同编号", "required", true, "hint", "请输入编号"),
                        "note", Map.of("content", "请确认用印文件已扫描上传"))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        String applied = post(APPLY_PATH, Map.of(
                "formType", formType,
                "approverUserIds", List.of(selfId()),
                "reason", "控件快照冒烟",
                "startDate", "2026-02-01",
                "ext", "{\"ctrls\":[{\"k\":\"text\",\"v\":\"HT-001\"},{\"k\":\"date\",\"v\":\"2026-02-02\"}]}"));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));

        String ext = jdbc.queryForObject(
                "select ext::text from hros_approval_form where id = ?", String.class, formId);
        // JSONB 序列化键间带空格, 去空格后按紧凑形断言
        String compact = ext.replace(" ", "");
        assertThat(compact).contains("\"k\":\"text\"").contains("\"n\":\"合同编号\"")
                .contains("\"t\":\"text\"").contains("\"v\":\"HT-001\"")
                .contains("\"k\":\"date\"").contains("\"v\":\"2026-02-02\"");
        // 空选填 (date 之外只有 text 填了; 金额走 amount 列不落 ctrls; note 非填写项)
        assertThat(compact).doesNotContain("请输入编号").doesNotContain("k\":\"amount")
                .doesNotContain("k\":\"note");
    }

    @Test
    @DisplayName("发起闸族: 未知控件/必填缺/杂键/note 非填写项/格式/超长 各 APR-1099 带人话")
    void applyGates() {
        String saved = post(SAVE_PATH, Map.of(
                "name", "闸族冒烟",
                "controls", List.of("text", "number", "date", "note"),
                "meta", Map.of(
                        "text", Map.of("name", "合同编号", "required", true),
                        "note", Map.of("content", "闸族说明"))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        // 未知控件 (未启用/不存在同文案)
        rejectContains(formType, "{\"ctrls\":[{\"k\":\"ghost\",\"v\":\"x\"}]}", "不存在或未启用");
        // 必填缺填 (控件名上屏)
        rejectContains(formType, "{\"ctrls\":[{\"k\":\"number\",\"v\":\"3\"}]}", "请填写「合同编号」");
        // 杂键 (自定义型 ext 顶层仅许 ctrls)
        rejectContains(formType, "{\"place\":\"杭州\"}", "不支持扩展字段");
        // note 非填写项 (金额走金额栏同拒)
        rejectContains(formType,
                "{\"ctrls\":[{\"k\":\"text\",\"v\":\"a\"},{\"k\":\"note\",\"v\":\"b\"}]}", "不是填写项");
        // 数字/日期格式
        rejectContains(formType,
                "{\"ctrls\":[{\"k\":\"text\",\"v\":\"a\"},{\"k\":\"number\",\"v\":\"3.5.5\"}]}", "须填写数字");
        rejectContains(formType,
                "{\"ctrls\":[{\"k\":\"text\",\"v\":\"a\"},{\"k\":\"date\",\"v\":\"2026/01/02\"}]}", "须为合法日期");
        // 超长 (text 200 上限)
        rejectContains(formType, "{\"ctrls\":[{\"k\":\"text\",\"v\":\"" + "x".repeat(201) + "\"}]}", "过长");
        // 正常最小载荷 (必填带值) = 过
        assertThat(code(post(APPLY_PATH, withExt(base(formType), "{\"ctrls\":[{\"k\":\"text\",\"v\":\"HT-9\"}]}"))))
                .isEqualTo("OK");
    }

    /** 基础发起载荷 (自审链绕无路由 APR-1072) */
    private Map<String, Object> base(int formType) {
        return Map.of(
                "formType", formType,
                "approverUserIds", List.of(selfId()),
                "reason", "闸族冒烟",
                "startDate", "2026-02-01");
    }

    /** 拒因断言缩写: 撞 APR-1099 且人话含 expected */
    private void rejectContains(int formType, String ext, String expected) {
        assertThat(post(APPLY_PATH, withExt(base(formType), ext))).contains(expected);
    }

    @Test
    @DisplayName("新建不带 controls = 空表单 (不预置金额控件, 免得与明细金额列一加就撞互斥闸)")
    void createWithoutControlsLeavesFormEmpty() {
        String saved = post(SAVE_PATH, Map.of("name", "空表单模板"));
        assertThat(code(saved)).isEqualTo("OK");
        // 回行 controls 为空 = 前端画布无预置卡; 金额控件闸随之关闭 (发起不许带金额)
        assertThat(saved).contains("\"controls\":[]");
        int formType = Integer.parseInt(dataValue(saved, "formType"));
        assertThat(post(APPLY_PATH, Map.of(
                "formType", formType,
                "approverUserIds", List.of(selfId()),
                "reason", "空表单冒烟",
                "startDate", "2026-02-01",
                "amount", 100))).as("无金额控件时发起带金额应拒")
                .contains("未启用金额控件");
    }

    @Test
    @DisplayName("类型保存闸: note 启用须配说明内容; 未知控件与 meta 键拒; 长度闸")
    void typeSaveGates() {
        assertThat(post(SAVE_PATH, Map.of("name", "说明未配",
                "controls", List.of("note")))).contains("说明文字控件须填写说明内容");
        assertThat(post(SAVE_PATH, Map.of("name", "未知控件",
                "controls", List.of("ghost")))).contains("未知表单控件");
        assertThat(post(SAVE_PATH, Map.of("name", "meta 键越界",
                "controls", List.of("text"),
                "meta", Map.of("number", Map.of())))).contains("未知表单控件");
        assertThat(post(SAVE_PATH, Map.of("name", "名超长",
                "controls", List.of("text"),
                "meta", Map.of("text", Map.of("name", "x".repeat(31)))))).contains("控件名过长");
        // note 带 content = 过; controls null (纯改名) 不动表单
        assertThat(code(post(SAVE_PATH, Map.of("name", "说明齐备",
                "controls", List.of("text", "note"),
                "meta", Map.of("note", Map.of("content", "说明文案")))))).isEqualTo("OK");
    }

    @Test
    @DisplayName("多实例: 同型两实例各自收值, 快照两行 k 不同 t 同; 缺名续例折带序号默认名")
    void multiInstanceSnapshot() {
        String saved = post(SAVE_PATH, Map.of(
                "name", "多实例借款单",
                "controls", List.of("text", "text#2", "date", "date#2", "note", "note#2"),
                "meta", Map.of(
                        "text", Map.of("name", "借款事由", "required", true),
                        "text#2", Map.of("name", "收款账户", "required", true),
                        "note", Map.of("content", "说明一"),
                        "note#2", Map.of("content", "说明二"))));
        assertThat(code(saved)).isEqualTo("OK");
        // 缺名归一: 首例不带尾号 (存量口径不变), 续例尾号区分
        assertThat(saved).contains("\"name\":\"日期\"").contains("\"name\":\"日期2\"");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        String applied = post(APPLY_PATH, withExt(base(formType), "{\"ctrls\":["
                + "{\"k\":\"text\",\"v\":\"周转\"},{\"k\":\"text#2\",\"v\":\"6222\"},"
                + "{\"k\":\"date#2\",\"v\":\"2026-03-01\"}]}"));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));

        String compact = jdbc.queryForObject("select ext::text from hros_approval_form where id = ?",
                String.class, formId).replace(" ", "");
        // 行内对应关系整行钉: k = 实例 id, t = 类型, n 取各自实例设置
        assertThat(compact)
                .contains("{\"k\":\"text\",\"n\":\"借款事由\",\"t\":\"text\",\"v\":\"周转\"}")
                .contains("{\"k\":\"text#2\",\"n\":\"收款账户\",\"t\":\"text\",\"v\":\"6222\"}")
                .contains("{\"k\":\"date#2\",\"n\":\"日期2\",\"t\":\"date\",\"v\":\"2026-03-01\"}");
        // 空选填实例 (date 首例) 不落; 说明文字两实例均非填写项
        assertThat(compact).doesNotContain("\"k\":\"date\"").doesNotContain("\"t\":\"note\"");
    }

    @Test
    @DisplayName("多实例发起闸: 必填/长度/数字/日期/绑定存在性/重复 对 <type>#2 实例同样生效")
    void multiInstanceApplyGates() {
        String saved = post(SAVE_PATH, Map.of(
                "name", "多实例闸族",
                "controls", List.of("text", "text#2", "number#2", "date#2", "member", "member#2"),
                "meta", Map.of("text#2", Map.of("name", "收款账户", "required", true))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));
        String ok = "{\"k\":\"text#2\",\"v\":\"6222\"}";

        // 续例必填缺填 (首例填了不顶替)
        rejectContains(formType, "{\"ctrls\":[{\"k\":\"text\",\"v\":\"a\"}]}", "请填写「收款账户」");
        rejectContains(formType, "{\"ctrls\":[{\"k\":\"text#2\",\"v\":\"" + "x".repeat(201) + "\"}]}", "过长");
        rejectContains(formType, "{\"ctrls\":[" + ok + ",{\"k\":\"number#2\",\"v\":\"3.5.5\"}]}", "须填写数字");
        rejectContains(formType, "{\"ctrls\":[" + ok + ",{\"k\":\"date#2\",\"v\":\"2026/01/02\"}]}", "须为合法日期");
        rejectContains(formType, "{\"ctrls\":[" + ok + ",{\"k\":\"member#2\",\"v\":\"999999999\"}]}",
                "选择的成员不存在");
        // 同实例重复填写仍拒; 未启用的续例照旧不识别
        rejectContains(formType, "{\"ctrls\":[" + ok + "," + ok + "]}", "重复填写");
        rejectContains(formType, "{\"ctrls\":[" + ok + ",{\"k\":\"text#3\",\"v\":\"x\"}]}", "不存在或未启用");
        // 各实例合法值 = 过
        assertThat(code(post(APPLY_PATH, withExt(base(formType), "{\"ctrls\":[" + ok
                + ",{\"k\":\"number#2\",\"v\":\"3.5\"},{\"k\":\"date#2\",\"v\":\"2026-01-02\"},"
                + "{\"k\":\"member\",\"v\":\"" + selfId() + "\"},{\"k\":\"member#2\",\"v\":\"" + selfId()
                + "\"}]}")))).isEqualTo("OK");
    }

    @Test
    @DisplayName("多实例保存闸: 金额/假期类型恒单实例; 实例标识形状; 说明文字各实例须配内容")
    void multiInstanceSaveGates() {
        assertThat(post(SAVE_PATH, Map.of("name", "金额续例",
                "controls", List.of("amount", "amount#2")))).contains("「金额」控件每张表单只能放一个");
        assertThat(post(SAVE_PATH, Map.of("name", "假种续例",
                "controls", List.of("leaveType", "leaveType#2")))).contains("「假期类型」控件每张表单只能放一个");
        for (String bad : List.of("text#1", "text#x", "text#02", "text#100", "text#")) {
            assertThat(post(SAVE_PATH, Map.of("name", "形状非法", "controls", List.of(bad))))
                    .contains("未知表单控件");
        }
        assertThat(post(SAVE_PATH, Map.of("name", "未知类型续例",
                "controls", List.of("ghost#2")))).contains("未知表单控件");
        assertThat(post(SAVE_PATH, Map.of("name", "续例说明未配",
                "controls", List.of("note", "note#2"),
                "meta", Map.of("note", Map.of("content", "只配了首例")))))
                .contains("说明文字控件须填写说明内容");
        assertThat(post(SAVE_PATH, Map.of("name", "meta 续例越界",
                "controls", List.of("text"),
                "meta", Map.of("text#2", Map.of())))).contains("未知表单控件");
    }

    /** 基础发起载荷换 ext */
    private Map<String, Object> withExt(Map<String, Object> base, String ext) {
        Map<String, Object> body = new HashMap<>(base);
        body.put("ext", ext);
        return body;
    }

    /** 冒烟账号 id (无路由定义 → 走自选链兜底, 发起带自审链绕 APR-1072) */
    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}
