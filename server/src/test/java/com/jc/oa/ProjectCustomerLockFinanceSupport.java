package com.jc.oa;

import com.jc.oa.common.base.handler.OaJsonb;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目所属客户锁定集成测试夹具 (ticket 04): 复用项目公开写口造客户锁定/维护,
 * 经报销审批、费用登记、开票、应收录入与回款公开接口构造财务事实, 直连 SQL 只作存量造数.
 */
abstract class ProjectCustomerLockFinanceSupport extends ProjectCustomerLockSupport {

    private final List<Long> createdForms = new ArrayList<>();

    @BeforeEach
    void ensureFinanceApprovalSeed() {
        ReimEngineSeedSupport.ensureTemplateRow(jdbc);
        ReimEngineSeedSupport.ensureFlowDefRow(jdbc);
        // 清理前序同 fork 测试遗留的软删应收行 (uk_fin_receivable_code 全表唯一, MyBatis-Plus 查号跳软删会撞键)
        jdbc.update("delete from fin_receivable where deleted = true");
    }

    @AfterEach
    void cleanFinanceForms() {
        for (Long formId : createdForms) {
            jdbc.update("delete from hros_approval_step where form_id = ?", formId);
            jdbc.update("delete from reim_reimbursement where approval_form_id = ?", formId);
            jdbc.update("delete from hros_approval_form where id = ?", formId);
        }
        createdForms.clear();
    }

    protected String createSimpleProject(String name) {
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        return read(created, "$.data.id", String.class);
    }

    protected long applyProjectReim(String projectCode, String projectName, String amount) {
        Map<String, Object> ext = new LinkedHashMap<>();
        ext.put("ctrls", List.of(Map.of("k", "dictPick", "v", "差旅费"),
                Map.of("k", "project", "v", "{\"id\":\"" + projectCode
                        + "\",\"name\":\"" + projectName + "\"}")));
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("dictPick", "项目费用");
        line.put("date", "2026-12-01");
        line.put("amount", amount);
        line.put("textarea", "");
        line.put("attach", List.of(Map.of("name", "e2e-发票.pdf", "size", 16,
                "path", "approval/test/fake.pdf")));
        ext.put("lines", List.of(Map.of("k", "lines", "rows", List.of(line))));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("formType", 2100);
        body.put("reason", "客户锁定测试报销");
        body.put("startDate", "2026-12-01");
        body.put("attachments", List.of(Map.of("name", "e2e-发票.pdf", "size", 16,
                "type", "application/pdf", "path", "approval/test/fake.pdf")));
        body.put("ext", OaJsonb.write(ext));
        String resp = post("/api/approval/form/apply", body);
        assertThat(read(resp, "$.code", String.class)).as(resp).isEqualTo("OK");
        long formId = Long.parseLong(read(resp, "$.data.form.id", String.class));
        createdForms.add(formId);
        return formId;
    }

    protected String saveProjectExpense(String projectCode, String amount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("kind", "project");
        body.put("project", projectCode);
        body.put("attributionMonth", "2026-12");
        body.put("occurredOn", "2026-12-10");
        body.put("amount", amount);
        body.put("category", "设备采购");
        body.put("remark", "客户锁定测试专项费用");
        String resp = post("/api/expense/save", body);
        assertThat(read(resp, "$.code", String.class)).as(resp).isEqualTo("OK");
        return read(resp, "$.data.id", String.class);
    }

    protected String launchInvoice(String projectCode, String invoiceNo, String amount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", pool);
        body.put("proj", projectCode);
        body.put("invoiceNo", invoiceNo);
        body.put("issuedOn", "2026-12-01");
        body.put("type", "专票");
        body.put("tax", "6%");
        body.put("deduct", "全额抵扣");
        body.put("amount", amount);
        String resp = post("/api/ar/invoice-launch", body);
        assertThat(read(resp, "$.code", String.class)).as(resp).isEqualTo("OK");
        return resp;
    }

    protected String manualReceivable(String projectCode, String amount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", pool);
        body.put("proj", projectCode);
        body.put("amount", amount);
        body.put("invoice", "");
        body.put("due", "2026-12-31");
        body.put("remark", "客户锁定测试应收");
        String resp = post("/api/ar/manual-entry", body);
        assertThat(read(resp, "$.code", String.class)).as(resp).isEqualTo("OK");
        return read(resp, "$.data.id", String.class);
    }

    protected String confirmReceipt(String receivableCode, String receivedOn) {
        String resp = post("/api/ar/confirm-pay",
                Map.of("id", receivableCode, "receivedOn", receivedOn));
        assertThat(read(resp, "$.code", String.class)).as(resp).isEqualTo("OK");
        return resp;
    }

    protected void assertChangeBlocked(String code, String name, String... reasonParts) {
        int logsBefore = logCount(code);
        String blocked = post("/api/project/update", updateBase(code, name, altCustomer));
        assertThat(read(blocked, "$.code", String.class)).as(blocked).isEqualTo("PRJ-0079");
        String message = read(blocked, "$.message", String.class);
        for (String part : reasonParts) {
            assertThat(message).contains(part);
        }
        assertThat(message).contains("新建项目");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where code = ?",
                Long.class, code)).isEqualTo(Long.valueOf(pool));
        assertThat(logCount(code)).isEqualTo(logsBefore);
    }

    protected int logCount(String code) {
        return jdbc.queryForObject("select count(*) from prj_change_log c join prj_project p on p.id = c.project_id "
                + "where p.code = ?", Integer.class, code);
    }
}
