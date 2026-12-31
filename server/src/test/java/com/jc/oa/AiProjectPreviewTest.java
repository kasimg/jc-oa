package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 项目预检集成测试 (计划档 §3.1 A P1–P16): 零副作用/逐项问题/安全句/403 点闸/审计/入参守卫。
 */
class AiProjectPreviewTest extends AiTestSupport {

    private static final String PATH = "/api/ai/v1/projects/preview";
    private static final String CUSTOMER_NAME = "预览客户A";
    private static final String PM_NAME = "AIP项目负责人";
    private Long bizUserId;
    private String bizKey;
    private String customerId;
    private String cs1;
    private String cs2;

    @BeforeEach
    void setUp() {
        aiProjectClean();
        aiProjectDictStubs();
        aiProjectGrantBusinessCreate();
        bizUserId = aiProjectUser("aip_biz", "AIP商务账号", "business");
        bizKey = aiProjectKey(bizUserId, "预检测试");
        Long pmUserId = aiProjectUser("aip_pm", PM_NAME, "business");
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, work_status, hire_date, sys_user_id) "
                + "values ('AIP-PM', ?, 1, 2, current_date - 30, ?)", PM_NAME, pmUserId);
        aiProjectUser("aip_pa", "AIP助理", "pa");
        customerId = aiProjectCustomer("AIP-C1", CUSTOMER_NAME, "商务甲");
        cs1 = aiProjectStage("AIP-阶段一", List.of("AIP-标注", "AIP-质检"), 1);
        cs2 = aiProjectStage("AIP-阶段二", List.of("AIP-复核"), 2);
    }

    @AfterEach
    void tearDown() {
        aiProjectClean();
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = 'business')");
    }

    @Test
    void p1ValidItemReadyAndZeroSideEffect() {
        List<String> tables = List.of("prj_project", "prj_pricing", "prj_pricing_line",
                "prj_change_log", "prj_status_log", "ai_idempotency_key");
        Map<String, Long> before = aiProjectCounts(tables);
        String body = aiOkBody(aiProjectPreview(bizKey, List.of(item("p1", "AIP-项目一"))));
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Integer>read(body, "$.data.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.ready")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.skipped")).isZero();
        assertThat(JsonPath.<Integer>read(body, "$.data.needsInput")).isZero();
        assertThat(JsonPath.<Integer>read(body, "$.data.failed")).isZero();
        Map<String, Object> it = aiItemAt(body, 0);
        assertThat(it).containsEntry("sourceRef", "p1").containsEntry("status", "READY")
                .containsEntry("code", "OK").containsEntry("message", "成功").containsEntry("retryable", false);
        assertThat(it.get("projectCode")).isNull();
        assertThat(JsonPath.<List<Object>>read(body, "$.data.items[0].issues")).isEmpty();
        assertThat(aiProjectCounts(tables)).isEqualTo(before);
    }

    @Test
    void p2StageRowMissingAndRequiredFields() {
        Map<String, Object> missingStage = item("p2a", "AIP-项目二");
        missingStage.put("customerStageIds", List.of(cs1, cs2));
        String body = ai0010Body(aiProjectPreview(bizKey, List.of(missingStage)));
        assertThat(JsonPath.<Integer>read(body, "$.data.needsInput")).isEqualTo(1);
        assertThat(aiItemAt(body, 0)).containsEntry("status", "NEEDS_INPUT");
        aiAssertHasIssue(aiIssues(body), "pricingRows", "PRICING_STAGE_ROW_MISSING");
        assertThat(aiIssue(aiIssues(body), "pricingRows", "PRICING_STAGE_ROW_MISSING"))
                .containsEntry("message", "每个客户环节至少需要一条计价行");
        Map<String, Object> missing = new LinkedHashMap<>();
        missing.put("sourceRef", "p2b");
        missing.put("customerId", customerId);
        missing.put("customerStageIds", List.of(cs1));
        String body2 = ai0010Body(aiProjectPreview(bizKey, List.of(missing)));
        List<Map<String, Object>> issues = aiIssues(body2);
        for (String field : List.of("name", "pms", "bizOwners", "started", "pricingRows")) {
            aiAssertHasIssue(issues, field, "INVALID_INPUT");
        }
        assertThat(aiItemAt(body2, 0).get("code")).isEqualTo(issues.get(0).get("code"));
    }

    @Test
    void p3CustomerNotFoundCasesNoNameLeak() {
        String deletedId = aiProjectInsertCustomer("AIP-DEL", "AIP已删客户", true);
        for (String cid : List.of("999999999", "abc", deletedId)) {
            Map<String, Object> item = item("p3", "AIP-项目三");
            item.put("customerId", cid);
            String body = ai0010Body(aiProjectPreview(bizKey, List.of(item)));
            assertThat(aiItemAt(body, 0)).containsEntry("status", "NEEDS_INPUT");
            assertThat(aiIssue(aiIssues(body), "customerId", "CUSTOMER_NOT_FOUND"))
                    .containsEntry("message", "客户不存在或不可见");
            assertThat(body).doesNotContain(CUSTOMER_NAME).doesNotContain("AIP已删客户");
        }
    }

    @Test
    void p4PmNotInPoolCases() {
        aiProjectUser("aip_unbound", "AIP无档案", "business");
        Long left = aiProjectUser("aip_left", "AIP离职", "business");
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, work_status, hire_date, sys_user_id) "
                + "values ('AIP-LEFT', 'AIP离职', 1, 4, current_date - 30, ?)", left);
        Long disabled = aiProjectUser("aip_disabled", "AIP停用", "business");
        jdbc.update("update sys_user set status = 1 where id = ?", disabled);
        for (String bad : List.of("AIP无档案", "AIP离职", "AIP停用", "不存在的人")) {
            Map<String, Object> item = item("p4", "AIP-项目四");
            item.put("pms", List.of(PM_NAME, bad));
            String body = ai0010Body(aiProjectPreview(bizKey, List.of(item)));
            Map<String, Object> issue = aiIssue(aiIssues(body), "pms", "PERSONNEL_NOT_IN_POOL");
            assertThat((String) issue.get("message")).contains(bad);
        }
    }

    @Test
    void p5BizOwnerOutsideCustomerPool() {
        Map<String, Object> item = item("p5", "AIP-项目五");
        item.put("bizOwners", List.of("商务甲", "外人"));
        String body = ai0010Body(aiProjectPreview(bizKey, List.of(item)));
        Map<String, Object> issue = aiIssue(aiIssues(body), "bizOwners", "BIZ_OWNER_NOT_IN_POOL");
        assertThat(JsonPath.<List<String>>read(issue, "$.candidates")).contains("商务甲");
    }

    @Test
    void p6AssistantOutsidePoolWithCandidates() {
        Map<String, Object> item = item("p6", "AIP-项目六");
        item.put("assistants", List.of("AIP助理", "外人助理"));
        String body = ai0010Body(aiProjectPreview(bizKey, List.of(item)));
        Map<String, Object> issue = aiIssue(aiIssues(body), "assistants", "ASSISTANT_NOT_IN_POOL");
        assertThat(JsonPath.<List<String>>read(issue, "$.candidates")).contains("AIP助理");
    }

    @Test
    void p7CustomerStageInvalidAndOverlap() {
        Map<String, Object> bad = item("p7a", "AIP-项目七");
        bad.put("customerStageIds", List.of("999999999"));
        String body = ai0010Body(aiProjectPreview(bizKey, List.of(bad)));
        aiAssertHasIssue(aiIssues(body), "customerStageIds", "CUSTOMER_STAGE_INVALID");
        String overlap = aiProjectStage("AIP-重叠阶段", List.of("AIP-标注"), 3);
        Map<String, Object> dup = item("p7b", "AIP-项目七B");
        dup.put("customerStageIds", List.of(cs1, overlap));
        dup.put("pricingRows", List.of(aiProjectRow(cs1), aiProjectRow(overlap)));
        String body2 = aiOkBody(aiProjectPreview(bizKey, List.of(dup)));
        assertThat(JsonPath.<Integer>read(body2, "$.data.ready")).isEqualTo(1);
        assertThat(aiItemAt(body2, 0)).containsEntry("status", "READY");
    }

    @Test
    void p8PricingRowInvalidCases() {
        Map<String, Object> emptyType = item("p8a", "AIP-项目八");
        emptyType.put("pricingRows", List.of(aiProjectRow(cs1, "", "条")));
        aiAssertHasIssue(aiIssues(ai0010Body(aiProjectPreview(bizKey, List.of(emptyType)))), "pricingRows", "PRICING_ROW_INVALID");
        Map<String, Object> badType = item("p8b", "AIP-项目八B");
        badType.put("pricingRows", List.of(aiProjectRow(cs1, "不存在类型", "条")));
        aiAssertHasIssue(aiIssues(ai0010Body(aiProjectPreview(bizKey, List.of(badType)))), "pricingRows", "PRICING_ROW_INVALID");
        Map<String, Object> dup = item("p8c", "AIP-项目八C");
        dup.put("pricingRows", List.of(aiProjectRow(cs1), aiProjectRow(cs1)));
        aiAssertHasIssue(aiIssues(ai0010Body(aiProjectPreview(bizKey, List.of(dup)))), "pricingRows", "PRICING_ROW_INVALID");
    }

    @Test
    void p9NameLeakUsesSafeMessageNoCustomerLeak() {
        Map<String, Object> item = item("p9", CUSTOMER_NAME + "-一期");
        String body = ai0010Body(aiProjectPreview(bizKey, List.of(item)));
        assertThat(aiIssue(aiIssues(body), "name", "PROJECT_NAME_CONTAINS_CUSTOMER"))
                .containsEntry("message", "项目名称包含客户信息，请改名");
        assertThat(body).doesNotContain(CUSTOMER_NAME).doesNotContain("AIP-C1");
    }

    @Test
    void p10NameDupSkippedNoCodeLeakAndSoftDeleteFree() {
        aiProjectInsertProject("AIP-LIVE-CODE-1", "AIP-同名项目", Long.valueOf(customerId), false, PM_NAME);
        String body = aiOkBody(aiProjectPreview(bizKey, List.of(item("p10", "AIP-同名项目"))));
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<Integer>read(body, "$.data.skipped")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.ready")).isZero();
        Map<String, Object> it = aiItemAt(body, 0);
        assertThat(it).containsEntry("status", "SKIPPED").containsEntry("code", "PROJECT_NAME_DUP")
                .containsEntry("message", "同客户下已存在同名项目，已跳过");
        assertThat(it.get("projectCode")).isNull();
        assertThat(body).doesNotContain("AIP-LIVE-CODE-1");
        aiProjectInsertProject("AIP-DEL-CODE-1", "AIP-软删同名项目", Long.valueOf(customerId), true, PM_NAME);
        String body2 = aiOkBody(aiProjectPreview(bizKey, List.of(item("p10b", "AIP-软删同名项目"))));
        assertThat(JsonPath.<String>read(body2, "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<Integer>read(body2, "$.data.ready")).isEqualTo(1);
        assertThat(aiItemAt(body2, 0)).containsEntry("status", "READY");
    }

    @Test
    void p11ContactNotInCustomer() {
        Map<String, Object> item = item("p11", "AIP-项目十一");
        item.put("customerContacts", List.of("999999999"));
        String body = ai0010Body(aiProjectPreview(bizKey, List.of(item)));
        aiAssertHasIssue(aiIssues(body), "customerContacts", "CONTACT_NOT_IN_CUSTOMER");
    }

    @Test
    void p12IllegalDates() {
        Map<String, Object> item = item("p12", "AIP-项目十二");
        item.put("started", "2026/09/01");
        item.put("deadline", "2026-02-30");
        String body = ai0010Body(aiProjectPreview(bizKey, List.of(item)));
        aiAssertHasIssue(aiIssues(body), "started", "INVALID_INPUT");
        aiAssertHasIssue(aiIssues(body), "deadline", "INVALID_INPUT");
        Map<String, Object> item2 = item("p12b", "AIP-项目十二B");
        item2.put("started", "2026-02-30");
        aiAssertHasIssue(aiIssues(ai0010Body(aiProjectPreview(bizKey, List.of(item2)))), "started", "INVALID_INPUT");
    }

    @Test
    void p13MixedBatchPreservesOrderAndCounts() {
        aiProjectInsertProject("AIP-MIX-DUP", "AIP-混批同名", Long.valueOf(customerId), false, PM_NAME);
        Map<String, Object> a = item("a", "AIP-混批甲");
        Map<String, Object> b = item("b", "AIP-混批同名");
        Map<String, Object> c = item("c", "AIP-混批丙");
        c.put("pms", List.of());
        String body = ai0010Body(aiProjectPreview(bizKey, List.of(a, b, c)));
        assertThat(JsonPath.<Integer>read(body, "$.data.total")).isEqualTo(3);
        assertThat(JsonPath.<Integer>read(body, "$.data.ready")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.skipped")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.needsInput")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.failed")).isZero();
        List<Map<String, Object>> items = JsonPath.read(body, "$.data.items");
        assertThat(items).extracting(i -> i.get("sourceRef")).containsExactly("a", "b", "c");
        assertThat(items).extracting(i -> i.get("status")).containsExactly("READY", "SKIPPED", "NEEDS_INPUT");
    }

    @Test
    void p14StaffWithoutCreatePointForbiddenAndAudited() {
        Long staff = aiProjectUser("aip_staff", "AIP员工", "staff");
        String key = aiProjectKey(staff, "员工预检");
        ResponseEntity<String> resp = aiProjectPreview(key, List.of(item("p14", "AIP-项目十四")));
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        String body = resp.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(body)).isEqualTo("AI-0008");
        assertThat(JsonPath.<String>read(body, "$.message")).isEqualTo("无权执行该操作");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
        Map<String, Object> row = jdbc.queryForMap("select operation, result_status, result_code "
                + "from ai_audit_log order by id desc limit 1");
        assertThat(row).containsEntry("operation", "projects.preview")
                .containsEntry("result_status", "FORBIDDEN").containsEntry("result_code", "AI-0008");
        assertThat(jdbc.queryForObject("select count(*) from ai_audit_log", Long.class)).isEqualTo(1L);
    }

    @Test
    void p15OuterShapeRejectedWithAi0003() {
        aiAssert0003(aiProjectPreview(bizKey, List.of()));
        List<Map<String, Object>> many = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            many.add(new LinkedHashMap<>());
        }
        aiAssert0003(aiProjectPreview(bizKey, many));
        HttpHeaders h = bearerHeader(bizKey);
        h.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> raw = rest.exchange(PATH, HttpMethod.POST,
                new HttpEntity<>("{not-json", h), String.class);
        assertThat(raw.getStatusCode().value()).isEqualTo(200);
        aiAssert0003Body(raw.getBody());
    }

    @Test
    void p16AuditRowForSuccessPreview() {
        String body = aiOkBody(aiProjectPreview(bizKey, List.of(item("p16", "AIP-项目十六"))));
        String traceId = JsonPath.read(body, "$.traceId");
        assertThat(traceId).isNotBlank();
        Map<String, Object> row = jdbc.queryForMap("select user_id, key_id, source, trace_id, operation, "
                + "params::text as params, result_status, result_code, error_reason, biz_codes::text as biz_codes "
                + "from ai_audit_log order by id desc limit 1");
        Long keyId = jdbc.queryForObject("select id from ai_api_key where user_id = ? order by id desc limit 1",
                Long.class, bizUserId);
        assertThat(row).containsEntry("user_id", bizUserId).containsEntry("key_id", keyId)
                .containsEntry("source", "AI_HTTP_V1").containsEntry("trace_id", traceId)
                .containsEntry("operation", "projects.preview").containsEntry("result_status", "SUCCESS")
                .containsEntry("result_code", "OK");
        assertThat(JsonPath.parse((String) row.get("params")).read("$.total", Integer.class)).isEqualTo(1);
        assertThat(row.get("error_reason")).isNull();
        assertThat(JsonPath.parse((String) row.get("biz_codes")).read("$", List.class)).isEmpty();
        assertThat((String) row.get("params")).doesNotContain(bizKey);
        assertThat(jdbc.queryForObject("select count(*) from ai_audit_log", Long.class)).isEqualTo(1L);
    }

    private Map<String, Object> item(String ref, String name) { return aiProjectItem(ref, name, customerId, PM_NAME, cs1); }
}
