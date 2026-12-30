package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 消息模板管理端点 (2026-10-20): 列表下发代码侧变量契约与 editable 标记;
 * 保存/恢复按契约校验占位符集合, 并通过 sys_msg_template_log 留痕。
 */
public class MsgTemplateApiTest extends SettleTestSupport {

    private static final String SUPPLIER_CONFIRM = "supplier_confirm";
    private static final String APPLY_CONTRACT =
            "申请单号 {applyCode} 项目 {projectName} 供应商 {supplierName} "
                    + "周期 {month} 金额 {amount} 发起人 {initiator}";

    @Test
    @SuppressWarnings("unchecked")
    void listCarriesVariableContractsAndReadonlyMarkForUnregistered() {
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/msg/templates"))
                .read("$.data.rows", List.class);
        Map<String, Object> supplier = rowOf(rows, SUPPLIER_CONFIRM);
        assertThat(supplier.get("editable")).isEqualTo(true);
        List<Map<String, Object>> vars = (List<Map<String, Object>>) supplier.get("vars");
        assertThat(vars).extracting((v) -> v.get("name"))
                .containsExactly("applyCode", "projectName", "supplierName", "month", "amount",
                        "initiator");
        assertThat(vars.get(0).get("label")).isEqualTo("申请单号");
        assertThat(vars.get(0).get("sample")).isEqualTo("SA-2603-001");
        // V6 存量里未在代码登记的模板只读 (无契约可校验)
        Map<String, Object> notice = rowOf(rows, "notice_broadcast");
        assertThat(notice.get("editable")).isEqualTo(false);
    }

    @Test
    void saveValidatesContractThenRestoresDefault() {
        try {
            assertInvalidRejected();
            assertSaveAndRestore();
        } finally {
            post("/api/msg/template-restore", Map.of("msgType", SUPPLIER_CONFIRM));
        }
    }

    private void assertInvalidRejected() {
        // 自造变量 → MSG-0006
        String unknown = post("/api/msg/template-save", Map.of(
                "msgType", SUPPLIER_CONFIRM,
                "title", "供应商确认",
                "content", APPLY_CONTRACT + " {nope}"));
        assertThat(code(unknown)).isEqualTo("MSG-0006");
        assertThat(message(unknown)).contains("nope");
        // 少一个声明变量 → MSG-0007
        String missing = post("/api/msg/template-save", Map.of(
                "msgType", SUPPLIER_CONFIRM,
                "title", "供应商确认",
                "content", "申请单号 {applyCode} 项目 {projectName}"));
        assertThat(code(missing)).isEqualTo("MSG-0007");
    }

    private void assertSaveAndRestore() {
        String saved = post("/api/msg/template-save", Map.of(
                "msgType", SUPPLIER_CONFIRM,
                "title", "供应商确认（新）",
                "content", APPLY_CONTRACT));
        assertThat(code(saved)).isEqualTo("OK");
        assertThat((String) JsonPath.parse(saved).read("$.data.title")).isEqualTo("供应商确认（新）");
        assertThat(jdbc.queryForObject("select title_tpl from sys_msg_template where msg_type = ?",
                String.class, SUPPLIER_CONFIRM)).isEqualTo("供应商确认（新）");
        assertThat(lastAction()).isEqualTo("update");
        // 恢复默认 → default_* 回写 + 留痕 restore
        String restored = post("/api/msg/template-restore", Map.of("msgType", SUPPLIER_CONFIRM));
        assertThat(code(restored)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select title_tpl = default_title and "
                + "content_tpl = default_content from sys_msg_template where msg_type = ?",
                Boolean.class, SUPPLIER_CONFIRM)).isTrue();
        assertThat(lastAction()).isEqualTo("restore");
    }

    private String lastAction() {
        return jdbc.queryForObject("select action from sys_msg_template_log "
                + "where template_id = (select id from sys_msg_template where msg_type = ?) "
                + "order by id desc limit 1", String.class, SUPPLIER_CONFIRM);
    }

    private static Map<String, Object> rowOf(List<Map<String, Object>> rows, String msgType) {
        return rows.stream().filter(r -> msgType.equals(r.get("msgType"))).findFirst()
                .orElseThrow(() -> new AssertionError("模板未下发: " + msgType));
    }
}
