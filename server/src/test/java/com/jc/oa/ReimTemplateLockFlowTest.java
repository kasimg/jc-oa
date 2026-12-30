package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 报销模板固化端到端 (2026-11-13 报销模板固化刀): 内置 2100 行的明细列经保存口被锁 ——
 * 原样保存放行 (改名明细块亦可), 动列配置即拒; 金额维度贯通: 明细金额列供给金额条件维
 * (迁移后模板形状 + 流程定义带金额条件可存, APR-1093 消失)。
 */
class ReimTemplateLockFlowTest extends ReimEngineSeedSupport {

    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final int FORM_TYPE = 2100;

    @BeforeEach
    void ensurePresetRowShape() {
        ensureReimTemplateRow();
        Integer n = jdbc.queryForObject("select count(*) from hros_approval_custom_type "
                + "where form_type = 2100 and deleted = false", Integer.class);
        assertThat(n).as("2100 模板行存在 (V238 建行)").isEqualTo(1);
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type = ?)", FORM_TYPE);
        jdbc.update("delete from hros_approval_form where form_type = ?", FORM_TYPE);
        jdbc.update("delete from reim_reimbursement where approval_form_id is not null");
        // 本类覆盖过 2100 默认定义 (金额分支); 物理删回, 由 ReimEngineMigrationFlowTest 的
        // @BeforeEach 按 V238 原文补种 (兄弟类清 >= 2000 同一口径)
        jdbc.update("delete from hros_approval_flow_def where form_type = ?", FORM_TYPE);
    }

    @Test
    @DisplayName("RT01 按基准形状原样保存放行; 只改明细块名也放行")
    void builtinShapeSaves() {
        Map<String, Object> body = saveBody("报销明细", builtinChildren());
        assertThat(code(post(SAVE_PATH, body))).isEqualTo("OK");

        Map<String, Object> renamed = saveBody("费用清单", builtinChildren());
        assertThat(code(post(SAVE_PATH, renamed))).as("块名可改").isEqualTo("OK");
    }

    @Test
    @DisplayName("RT02 改列名/改必填/加列 = 拒 (列锁文案上屏)")
    void lockedColumnsRejected() {
        List<Map<String, Object>> renamed = builtinChildren();
        renamed.get(2).put("name", "金额");
        assertThat(post(SAVE_PATH, saveBody("报销明细", renamed)))
                .contains("内置报销模板的明细列已锁定");

        List<Map<String, Object>> requiredOff = builtinChildren();
        requiredOff.get(0).put("required", false);
        assertThat(post(SAVE_PATH, saveBody("报销明细", requiredOff)))
                .contains("内置报销模板的明细列已锁定");

        List<Map<String, Object>> added = builtinChildren();
        added.add(new LinkedHashMap<>(Map.of("t", "text", "name", "备注",
                "required", false)));
        assertThat(post(SAVE_PATH, saveBody("报销明细", added)))
                .contains("内置报销模板的明细列已锁定");
    }

    @Test
    @DisplayName("RT03 金额维度贯通: 报销模板 (明细金额列) 带金额条件的流程定义可保存 (APR-1093 消失)")
    void amountDimAvailableForReim() {
        assertThat(code(post("/api/approval/flowdef/save", amountFlowBody())))
                .as("明细金额列供给金额维, 不再报「未提供金额维度」")
                .isEqualTo("OK");
    }

    @Test
    @DisplayName("RT04 明细金额列型发起: 金额由明细合计权威落列")
    void linesTotalDrivesAmount() {
        assertThat(code(post("/api/approval/flowdef/save", amountFlowBody()))).isEqualTo("OK");
        Map<String, Object> body = new HashMap<>();
        body.put("formType", FORM_TYPE);
        body.put("approverUserIds", List.of(String.valueOf(selfId())));
        body.put("reason", "模板固化冒烟");
        body.put("ext", "{\"ctrls\":[{\"k\":\"dictPick\",\"v\":\"差旅费\"}],"
                + "\"lines\":[{\"k\":\"lines\",\"rows\":[{\"dictPick\":\"项目费用\","
                + "\"date\":\"2026-11-13\",\"amount\":\"680\","
                + "\"textarea\":\"\",\"attach\":[{\"name\":\"a.pdf\",\"path\":\"approval/t/a.pdf\"}]}]}]}");
        body.put("amount", 1);
        String resp = post(APPLY_PATH, body);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select amount from hros_approval_form where id = ?",
                BigDecimal.class,
                Long.parseLong(dataValue(resp, "form.id"))))
                .as("明细合计覆盖请求金额").isEqualByComparingTo("680");
    }

    // ──── 夹具 ────

    /** 保存载荷 (id 定位 2100 行; controls 与 meta 成对整体替换) */
    private Map<String, Object> saveBody(String linesName, List<Map<String, Object>> children) {
        Long id = jdbc.queryForObject("select id from hros_approval_custom_type "
                + "where form_type = ? and deleted = false", Long.class, FORM_TYPE);
        return Map.of(
                "id", String.valueOf(id),
                "name", "报销",
                "controls", List.of("dictPick", "text", "project", "lines"),
                "meta", Map.of(
                        "dictPick", Map.of("name", "报销类型",
                                "dictType", "expense_flow_type", "required", true),
                        "text", Map.of("name", "报销事由", "required", false),
                        "project", Map.of("name", "关联项目", "required", false),
                        "lines", Map.of("name", linesName, "required", true,
                                "children", children)));
    }

    /** 内置五列原样 (可变行: 反例逐列改值) */
    private static List<Map<String, Object>> builtinChildren() {
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(new LinkedHashMap<>(Map.of("t", "dictPick", "name", "费用类型",
                "dictType", "expense_type", "required", true)));
        rows.add(new LinkedHashMap<>(Map.of("t", "date", "name", "发生时间",
                "required", true)));
        rows.add(new LinkedHashMap<>(Map.of("t", "amount", "name", "费用金额",
                "required", true)));
        rows.add(new LinkedHashMap<>(Map.of("t", "textarea", "name", "费用说明",
                "required", false)));
        rows.add(new LinkedHashMap<>(Map.of("t", "attach", "name", "",
                "required", true)));
        return rows;
    }

    /** 金额分支流程定义 (≥9999 不可达, 仅验维度闸放行) */
    private Map<String, Object> amountFlowBody() {
        long approver = selfId();
        String tree = """
            [{"kind":"branch",
              "branches":[{"name":"大额","priority":1,
                "conditions":[{"dim":"amount","op":2,"value":9999}],
                "nodes":[{"kind":"approver","mode":"any","source":"members",
                  "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(approver, approver);
        Map<String, Object> body = new HashMap<>();
        body.put("formType", FORM_TYPE);
        body.put("defKind", 1);
        body.put("name", "报销金额分支");
        body.put("tree", tree);
        body.put("scopeKind", 1);
        body.put("scopeValues", List.of());
        body.put("dedupMode", 1);
        body.put("emptyNodeMode", 1);
        body.put("enabled", true);
        return body;
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}
