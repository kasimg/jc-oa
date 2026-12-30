package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 报销归属月 / 其他应付集成测试夹具: 在项目对账台账夹具上补 2100 审批发起-终审-驳回、
 * 报销读行与财务改归属月帮手。项目/客户结算/供应商申请数据仍走父类夹具, 断言全走 HTTP 读口。
 */
@SuppressWarnings("unchecked")
abstract class ReimAttributionTestSupport extends ReconcileLedgerTestSupport {

    protected static final int REIM_FORM_TYPE = 2100;
    protected static final String APPLY_PATH = "/api/approval/form/apply";
    protected static final String APPROVE_PATH = "/api/approval/form/approve";
    protected static final String REJECT_PATH = "/api/approval/form/reject";
    protected static final String PERIOD_PATH = "/api/reim/attribution-month";
    protected static final String MARK_PAID_PATH = "/api/reim/mark-paid";
    private static final String APPLICANT_PASSWORD = "SettleSmoke123";
    private static final String APPROVER_PASSWORD = "Approve2026";

    private final Map<Long, String> officerSessions = new HashMap<>();
    private final List<Long> createdForms = new ArrayList<>();

    @BeforeEach
    void ensureAttributionEngineSeed() {
        ReimEngineSeedSupport.ensureTemplateRow(jdbc);
        ReimEngineSeedSupport.ensureFlowDefRow(jdbc);
    }

    @AfterEach
    void cleanAttributionForms() {
        OaTime.pinForTest(null);
        for (Long formId : createdForms) {
            jdbc.update("delete from hros_approval_step where form_id = ?", formId);
            jdbc.update("delete from reim_reimbursement where approval_form_id = ?", formId);
            jdbc.update("delete from hros_approval_form where id = ?", formId);
        }
        createdForms.clear();
        officerSessions.clear();
    }

    /** 发起报销单 (引擎自定义型 2100); attributionMonth 为空 = 不填归属月 (服务端取发生月份) */
    protected long applyReim(String projectCode, String projectName, String occurredOn,
            String attributionMonth, String amount) {
        String resp = applyReimRaw(projectCode, projectName, occurredOn, attributionMonth, amount);
        assertOk(resp);
        long formId = Long.parseLong(dataValue(resp, "form.id"));
        createdForms.add(formId);
        return formId;
    }

    protected String applyReimRaw(String projectCode, String projectName, String occurredOn,
            String attributionMonth, String amount) {
        Map<String, Object> ext = new HashMap<>();
        ext.put("ctrls", ctrls(projectCode, projectName, attributionMonth));
        ext.put("lines", lines(occurredOn, amount));
        Map<String, Object> body = new HashMap<>();
        body.put("formType", REIM_FORM_TYPE);
        body.put("reason", "报销归属月集成测试");
        body.put("startDate", occurredOn);
        body.put("attachments", List.of(Map.of("name", "e2e-发票.pdf", "size", 16, "type",
                "application/pdf", "path", "approval/test/fake.pdf")));
        body.put("ext", OaJsonb.write(ext));
        return post(APPLY_PATH, body);
    }

    private static List<Map<String, Object>> ctrls(String projectCode, String projectName,
            String attributionMonth) {
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(Map.of("k", "dictPick", "v", "差旅费"));
        if (projectCode != null) {
            out.add(Map.of("k", "project", "v", "{\"id\":\"" + projectCode
                    + "\",\"name\":\"" + projectName + "\"}"));
        }
        if (attributionMonth != null) {
            out.add(Map.of("k", "text#2", "v", attributionMonth));
        }
        return out;
    }

    private static List<Map<String, Object>> lines(String occurredOn, String amount) {
        Map<String, Object> row = new HashMap<>();
        row.put("dictPick", "项目费用");
        row.put("date", occurredOn);
        row.put("amount", amount);
        row.put("textarea", "");
        row.put("attach", List.of(Map.of("name", "e2e-发票.pdf", "size", 16,
                "path", "approval/test/fake.pdf")));
        return List.of(Map.of("k", "lines", "rows", List.of(row)));
    }

    /** 报销读端点按审批单锚取行 (当前会话 = 冒烟 admin 会话) */
    protected Map<String, Object> reimRow(long formId) {
        String body = get("/api/reimbursements");
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        return rows.stream()
                .filter(r -> String.valueOf(formId).equals(String.valueOf(r.get("approvalFormId"))))
                .findFirst().orElseThrow(() -> new AssertionError("缺报销行 form=" + formId));
    }

    protected void approveOnce(long formId) {
        Long uid = currentApproverId(formId);
        assertThat(uid).as("当前应有待审人").isNotNull();
        assertOk(postAs(officerSession(uid), APPROVE_PATH,
                Map.of("id", String.valueOf(formId), "comment", "同意")));
    }

    protected void approveToEnd(long formId) {
        for (int i = 0; i < 12; i++) {
            Long uid = currentApproverId(formId);
            if (uid == null) {
                assertThat(jdbc.queryForObject("select status from hros_approval_form where id = ?",
                        Integer.class, formId)).as("终局已通过").isEqualTo(2);
                return;
            }
            assertOk(postAs(officerSession(uid), APPROVE_PATH,
                    Map.of("id", String.valueOf(formId), "comment", "同意")));
        }
        throw new AssertionError("审批链未在预期步数内终局: form " + formId);
    }

    protected void rejectAtFirst(long formId) {
        Long uid = currentApproverId(formId);
        assertThat(uid).isNotNull();
        assertOk(postAs(officerSession(uid), REJECT_PATH,
                Map.of("id", String.valueOf(formId), "comment", "测试驳回")));
    }

    private Long currentApproverId(long formId) {
        return jdbc.queryForObject("select current_approver_user_id from hros_approval_form "
                + "where id = ?", Long.class, formId);
    }

    private String officerSession(long userId) {
        return officerSessions.computeIfAbsent(userId, id -> {
            String username = jdbc.queryForObject("select username from sys_user where id = ?",
                    String.class, id);
            return loginSession(username, username.startsWith("seed_apr")
                    ? APPROVER_PASSWORD : APPLICANT_PASSWORD);
        });
    }

    protected int postStatus(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        return resp.getStatusCode().value();
    }

    protected static void assertOk(String resp) {
        assertThat(code(resp)).as(resp).isEqualTo("OK");
    }

    protected static String dataValue(String json, String path) {
        Object value = JsonPath.parse(json).read("$.data." + path, Object.class);
        return value == null ? null : String.valueOf(value);
    }
}
