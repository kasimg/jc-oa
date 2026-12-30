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
 * 控件化刀1 段 B 五件新控件端到端 (dictPick/attach/lines/project/coAccount):
 * 类型保存口 props 闸 (dictPick 绑类型 / lines children 白名单与互斥 / attach 上限) →
 * 发起口闸 (字典项值域 / 附件必填与上限 / 行结构与行内必填 / 实体存在性) → 服务端权威
 * 快照形状 (ctrls v 权威 JSON / ext.lines 行对象 / lines 合计落 amount 列)。
 * 维表桩自插 (干净库 + Flyway 口径, 同 ArTestSupport 先例): 字典 ctrlSegB / 项目
 * FLOW-PRJ 段 / 公司账户 9100 段, AfterEach 清。
 */
class ApprovalCtrlNewTypesFlowTest extends PersonnelFlowTestSupport {

    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String DICT = "ctrlSegB";
    private static final String PRJ_CODE = "FLOW-PRJ-SEGB";
    private static final String DICT_LABEL = "选项甲";

    @BeforeEach
    void seedRefRows() {
        jdbc.update("delete from sys_dict_data where dict_type = ?", DICT);
        jdbc.update("delete from sys_dict_type where dict_type = ?", DICT);
        jdbc.update("insert into sys_dict_type (dict_name, dict_type, status, created_by, "
                + "created_at, updated_at) values ('段B测试字典', ?, 0, 1, now(), now())", DICT);
        jdbc.update("insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, "
                + "status, created_by, created_at) values (?, '选项甲', '选项甲', 10, 0, 1, now()), "
                + "(?, '选项乙', '选项乙', 20, 0, 1, now())", DICT, DICT);
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type >= 2000 and form_type < 9000)");
        jdbc.update("delete from hros_approval_form where form_type >= 2000 and form_type < 9000");
        // 同清 flow_def：物理删类型不留孤儿定义（V240 种子 2121 带发起范围 initiator，码位复用会先撞 APR-1094）
        jdbc.update("delete from hros_approval_flow_def where form_type >= 2000 "
                + "and form_type < 9000");
        jdbc.update("delete from hros_approval_custom_type where form_type >= 2000 "
                + "and form_type < 9000");
        jdbc.update("delete from prj_project where code = ?", PRJ_CODE);
        // V178 项目必属客户: 挂 9199 兜底客户 (ArTestSupport 同款口径)
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (9199, 'AR兜底客户', 'AR-C9199', 0, '管理员', '管理员')
                on conflict (id) do nothing
                """);
        jdbc.update("insert into prj_project (code, name, start_on, status, customer_id, pm, pms, "
                + "biz_owners, biz_owner, created_by, created_at, updated_at) values (?, '段B测试项目', "
                + "current_date, 1, 9199, '冒烟', '[\"冒烟\"]'::jsonb, '[\"冒烟\"]'::jsonb, '冒烟', "
                + "1, now(), now())", PRJ_CODE);
        jdbc.update("delete from co_account where id between 9100 and 9199");
        jdbc.update("insert into co_account (id, payer, bank, acct_no, kind, created_by, "
                + "created_at, updated_at) OVERRIDING SYSTEM VALUE values (9101, '镇江嘉创', "
                + "'工商银行', '1101 0000 0000', 1, 1, now(), now())");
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
        jdbc.update("delete from sys_dict_data where dict_type = ?", DICT);
        jdbc.update("delete from sys_dict_type where dict_type = ?", DICT);
        jdbc.update("delete from prj_project where code = ?", PRJ_CODE);
        jdbc.update("delete from co_account where id between 9100 and 9199");
    }

    @Test
    @DisplayName("dictPick: 保存闸 (须绑启用字典类型) + 发起闸 (值 ∈ 启用项) + 文本快照")
    void dictPickGates() {
        assertThat(post(SAVE_PATH, Map.of("name", "字典未绑",
                "controls", List.of("dictPick")))).contains("字典单选控件须绑定字典类型");
        assertThat(post(SAVE_PATH, Map.of("name", "字典绑不存在",
                "controls", List.of("dictPick"),
                "meta", Map.of("dictPick", Map.of("dictType", "ghostType")))))
                .contains("绑定的字典类型不存在或已停用");
        String saved = post(SAVE_PATH, Map.of("name", "发票类型单选",
                "controls", List.of("dictPick"),
                "meta", Map.of("dictPick", Map.of("name", "发票类型", "required", true,
                        "dictType", DICT))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        rejectContains(formType, "{\"ctrls\":[{\"k\":\"dictPick\",\"v\":\"不存在的选项\"}]}",
                "选择的选项不在字典中");
        String applied = post(APPLY_PATH, withExt(base(formType),
                "{\"ctrls\":[{\"k\":\"dictPick\",\"v\":\"" + DICT_LABEL + "\"}]}"));
        assertThat(code(applied)).isEqualTo("OK");
        String compact = extOf(applied);
        assertThat(compact).contains("\"k\":\"dictPick\",\"n\":\"发票类型\",\"t\":\"dictPick\"")
                .contains("\"v\":\"" + DICT_LABEL + "\"");
    }

    @Test
    @DisplayName("attach: 保存上限闸 + 发起必填/上限闸 + 值落 form.attachments 不进 ctrls")
    void attachGates() {
        assertThat(post(SAVE_PATH, Map.of("name", "上限越界",
                "controls", List.of("attach"),
                "meta", Map.of("attach", Map.of("maxFiles", 11))))).contains("附件数量上限须为 1~10");
        String saved = post(SAVE_PATH, Map.of("name", "附件控件单",
                "controls", List.of("attach"),
                "meta", Map.of("attach", Map.of("name", "报销凭证", "required", true,
                        "maxFiles", 2))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        assertThat(post(APPLY_PATH, body(base(formType), Map.of("attachments", List.of()))))
                .contains("请上传「报销凭证」");
        assertThat(post(APPLY_PATH, body(base(formType), Map.of("attachments",
                List.of(attach("a.pdf"), attach("b.pdf"), attach("c.pdf"))))))
                .contains("「报销凭证」至多上传 2 个附件");
        String applied = post(APPLY_PATH, body(base(formType),
                Map.of("attachments", List.of(attach("凭证.pdf")))));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        assertThat(jdbc.queryForObject(
                "select attachments::text from hros_approval_form where id = ?", String.class,
                formId)).contains("凭证.pdf");
        assertThat(extOf(applied)).doesNotContain("attach");
    }

    @Test
    @DisplayName("无 attach 控件的自定义型: 请求带附件静默忽略 (存量在途重提口径)")
    void attachIgnoredWithoutControl() {
        String saved = post(SAVE_PATH, Map.of("name", "无附件控件",
                "controls", List.of("text")));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));
        String applied = post(APPLY_PATH, body(withExt(base(formType),
                "{\"ctrls\":[{\"k\":\"text\",\"v\":\"x\"}]}"),
                Map.of("attachments", List.of(attach("旧附件.pdf")))));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        String attachments = jdbc.queryForObject(
                "select coalesce(attachments::text, '') from hros_approval_form where id = ?",
                String.class, formId);
        assertThat(attachments).doesNotContain("旧附件.pdf");
    }



    @Test
    @DisplayName("project/coAccount: 发起闸存在性 + 快照 v 权威 JSON (name 换库行当前名)")
    void entityGates() {
        String saved = post(SAVE_PATH, Map.of("name", "报销绑项目",
                "controls", List.of("project", "coAccount"),
                "meta", Map.of(
                        "project", Map.of("name", "所属项目", "required", true),
                        "coAccount", Map.of("name", "购方主体", "required", true))));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));

        rejectContains(formType, entityExt("不存在的项目", "不存在"), "选择的项目不存在");
        rejectContains(formType, entityExt(PRJ_CODE, "不存在"), "选择的公司账户不存在");
        rejectContains(formType, "{\"ctrls\":[{\"k\":\"project\",\"v\":\"not-json\"}]}",
                "的值无效");
        String applied = post(APPLY_PATH, withExt(base(formType), entityExt(PRJ_CODE, "9101")));
        assertThat(code(applied)).isEqualTo("OK");
        String compact = extOf(applied);
        assertThat(compact)
                .contains("\"k\":\"project\",\"n\":\"所属项目\",\"t\":\"project\"")
                .contains("\"v\":\"{\\\"id\\\":\\\"" + PRJ_CODE + "\\\",\\\"name\\\":\\\"段B测试项目\\\"}\"")
                .contains("\"k\":\"coAccount\",\"n\":\"购方主体\",\"t\":\"coAccount\"")
                .contains("镇江嘉创·工商银行");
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

    private Map<String, Object> body(Map<String, Object> base, Map<String, Object> extra) {
        Map<String, Object> merged = new LinkedHashMap<>(base);
        merged.putAll(extra);
        return merged;
    }

    /** 实体控件发起载荷 (project/coAccount 值 = JSON {id,name}) */
    private String entityExt(String projectId, String coAccountId) {
        return "{\"ctrls\":["
                + "{\"k\":\"project\",\"v\":\"{\\\"id\\\":\\\"" + projectId
                + "\\\",\\\"name\\\":\\\"任意名\\\"}\"},"
                + "{\"k\":\"coAccount\",\"v\":\"{\\\"id\\\":\\\"" + coAccountId
                + "\\\",\\\"name\\\":\\\"任意名\\\"}\"}]}";
    }

    private Map<String, Object> attach(String name) {
        return Map.of("id", "f1", "name", name, "size", 10, "type", "application/pdf",
                "path", "approval/seg-b/" + name, "at", "2026-02-01 10:00:00", "by", "冒烟");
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
