package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.ai.dto.AiProjectBatchRequest;
import com.jc.oa.ai.util.AiKeyUtils;
import com.jc.oa.common.base.handler.OaJsonb;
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
 * AI 项目批量创建集成测试 (计划档 §3.1 B B1–B11): 幂等占位/重放/冲突/处理中/用户隔离,
 * 逐项独立成败/同名跳过/安全文案, 403 点闸, 审计行与入参守卫。
 */
class AiProjectBatchCreateTest extends AiTestSupport {

    private static final String PATH = "/api/ai/v1/projects/batch-create";
    private static final String CUSTOMER_NAME = "批量客户A";
    private static final String PM_NAME = "AIP项目负责人";
    private Long bizUserId;
    private String bizKey;
    private String customerId;
    private String cs1;

    @BeforeEach
    void setUp() {
        aiProjectClean();
        aiProjectDictStubs();
        aiProjectGrantBusinessCreate();
        bizUserId = aiProjectUser("aip_biz", "AIP商务账号", "business");
        bizKey = aiProjectKey(bizUserId, "批量创建测试");
        Long pmUserId = aiProjectUser("aip_pm", PM_NAME, "business");
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, work_status, hire_date, sys_user_id) "
                + "values ('AIP-PM', ?, 1, 2, current_date - 30, ?)", PM_NAME, pmUserId);
        aiProjectUser("aip_pa", "AIP助理", "pa");
        customerId = aiProjectCustomer("AIP-C1", CUSTOMER_NAME, "商务甲");
        cs1 = aiProjectStage("AIP-阶段一", List.of("AIP-标注"), 1);
    }

    @AfterEach
    void tearDown() {
        aiProjectClean();
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = 'business')");
    }

    @Test
    void b1ValidCreatePersistsProjectAndAudit() {
        ResponseEntity<String> resp = batchRaw(bizKey, "k-1", List.of(item("b1", "AIP-批量一")));
        String body = aiOkBody(resp);
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Integer>read(body, "$.data.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.created")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.skipped")).isZero();
        assertThat(JsonPath.<Integer>read(body, "$.data.needsInput")).isZero();
        assertThat(JsonPath.<Integer>read(body, "$.data.failed")).isZero();
        Map<String, Object> it = aiItemAt(body, 0);
        assertThat(it).containsEntry("sourceRef", "b1").containsEntry("status", "CREATED")
                .containsEntry("code", "OK").containsEntry("message", "成功")
                .containsEntry("retryable", false);
        String projectCode = (String) it.get("projectCode");
        assertThat(projectCode).matches("^project-\\d{8}-\\d+$");
        assertThat(JsonPath.<List<Object>>read(body, "$.data.items[0].issues")).isEmpty();
        Map<String, Object> row = jdbc.queryForMap("select id, name, customer_id, pms::text as pms, "
                + "biz_owners::text as biz_owners, customer_stage_ids::text as customer_stage_ids "
                + "from prj_project where code = ?", projectCode);
        assertThat(row).containsEntry("name", "AIP-批量一");
        assertThat(((Number) row.get("customer_id")).longValue()).isEqualTo(Long.parseLong(customerId));
        assertThat((String) row.get("pms")).contains(PM_NAME);
        assertThat((String) row.get("biz_owners")).contains("商务甲");
        assertThat((String) row.get("customer_stage_ids")).contains(cs1);
        assertThat(jdbc.queryForObject("select count(*) from prj_customer_pricing where project_id = ?",
                Long.class, row.get("id"))).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from prj_pricing_line where project_id = ?",
                Long.class, row.get("id"))).isZero();
        assertThat(jdbc.queryForObject("select count(*) from prj_pricing where project_id = ?",
                Long.class, row.get("id"))).isZero();
        Map<String, Object> audit = jdbc.queryForMap("select operation, result_status, result_code, "
                + "biz_codes::text as biz_codes from ai_audit_log order by id desc limit 1");
        assertThat(audit).containsEntry("operation", "projects.batch-create")
                .containsEntry("result_status", "SUCCESS").containsEntry("result_code", "OK");
        assertThat(JsonPath.<List<String>>read((String) audit.get("biz_codes"), "$"))
                .containsExactly(projectCode);
    }
    @Test
    void b2MixedBatchCountsOrderAndOnlyOneCreated() {
        aiProjectInsertProject("AIP-B2-DUP", "AIP-批内同名", Long.valueOf(customerId), false, PM_NAME);
        Map<String, Object> missingPms = item("b2c", "AIP-缺负责人");
        missingPms.put("pms", List.of());
        String body = aiOkBody(batchRaw(bizKey, "k-2",
                List.of(item("b2a", "AIP-批内新政"), item("b2b", "AIP-批内同名"), missingPms)));
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("PARTIAL_SUCCESS");
        assertThat(code(body)).isEqualTo("AI-0010");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Integer>read(body, "$.data.total")).isEqualTo(3);
        assertThat(JsonPath.<Integer>read(body, "$.data.created")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.skipped")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.needsInput")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.failed")).isZero();
        List<Map<String, Object>> items = JsonPath.read(body, "$.data.items");
        assertThat(items).extracting(i -> i.get("sourceRef")).containsExactly("b2a", "b2b", "b2c");
        assertThat(items).extracting(i -> i.get("status")).containsExactly("CREATED", "SKIPPED", "NEEDS_INPUT");
        assertThat(items.get(0).get("projectCode")).isNotNull();
        assertThat(items.get(1)).containsEntry("code", "PROJECT_NAME_DUP")
                .containsEntry("message", "同客户下已存在同名项目，已跳过");
        assertThat(items.get(1).get("projectCode")).isNull();
        assertThat(JsonPath.<List<Object>>read(body, "$.data.items[1].issues")).isEmpty();
        aiAssertHasIssue(JsonPath.read(body, "$.data.items[2].issues"), "pms", "INVALID_INPUT");
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name in "
                + "('AIP-批内新政','AIP-批内同名','AIP-缺负责人')", Long.class)).isEqualTo(2L);
    }
    @Test
    void b3SameNameTwiceInBatchSecondSkipped() {
        String body = aiOkBody(batchRaw(bizKey, "k-3",
                List.of(item("b3a", "AIP-双胞胎"), item("b3b", "AIP-双胞胎"))));
        assertThat(code(body)).isEqualTo("OK");
        assertThat(JsonPath.<Integer>read(body, "$.data.created")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.skipped")).isEqualTo(1);
        assertThat(JsonPath.<String>read(body, "$.data.items[0].status")).isEqualTo("CREATED");
        assertThat(JsonPath.<String>read(body, "$.data.items[1].status")).isEqualTo("SKIPPED");
        assertThat(JsonPath.<String>read(body, "$.data.items[1].code")).isEqualTo("PROJECT_NAME_DUP");
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name = 'AIP-双胞胎'",
                Long.class)).isEqualTo(1L);
    }
    @Test
    void b4MissingBlankOrTooLongKeyRejectedNoRows() {
        long before = jdbc.queryForObject("select count(*) from prj_project", Long.class);
        List<Map<String, Object>> items = List.of(item("b4", "AIP-缺头"));
        aiAssert0003(batchRaw(bizKey, null, items));
        aiAssert0003(batchRaw(bizKey, "   ", items));
        aiAssert0003(batchRaw(bizKey, "k".repeat(101), items));
        assertThat(jdbc.queryForObject("select count(*) from prj_project", Long.class)).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key", Long.class)).isZero();
    }
    @Test
    void b5ReplaySameBodyReturnsStoredSnapshotOnceAudited() {
        List<Map<String, Object>> items = List.of(item("b5", "AIP-幂等重放"));
        ResponseEntity<String> first = batchRaw(bizKey, "k-5", items);
        ResponseEntity<String> second = batchRaw(bizKey, "k-5", items);
        String body = aiOkBody(first);
        assertThat(aiOkBody(second)).isEqualTo(body);
        String projectCode = JsonPath.read(body, "$.data.items[0].projectCode");
        assertThat(JsonPath.<String>read(second.getBody(), "$.data.items[0].projectCode")).isEqualTo(projectCode);
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name = 'AIP-幂等重放'",
                Long.class)).isEqualTo(1L);
        Map<String, Object> idem = jdbc.queryForMap("select response_json from ai_idempotency_key "
                + "where user_id = ? and idem_key = 'k-5'", bizUserId);
        assertThat((String) idem.get("response_json")).isNotBlank().contains(projectCode);
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from ai_audit_log", Long.class)).isEqualTo(1L);
    }
    @Test
    void b6SameKeyDifferentBodyConflictsAndKeepsSnapshot() {
        aiOkBody(batchRaw(bizKey, "k-6", List.of(item("b6a", "AIP-异体甲"))));
        String before = jdbc.queryForObject("select response_json from ai_idempotency_key "
                + "where user_id = ? and idem_key = 'k-6'", String.class, bizUserId);
        ResponseEntity<String> resp = batchRaw(bizKey, "k-6", List.of(item("b6b", "AIP-异体乙")));
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(body)).isEqualTo("AI-0012");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name = 'AIP-异体乙'",
                Long.class)).isZero();
        assertThat(jdbc.queryForObject("select response_json from ai_idempotency_key "
                + "where user_id = ? and idem_key = 'k-6'", String.class, bizUserId)).isEqualTo(before);
    }

    @Test
    void b12InProgressPlaceholderRejectedAsRetryable() {
        List<Map<String, Object>> items = List.of(item("b12", "AIP-处理中"));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items);
        AiProjectBatchRequest req = OaJsonb.mapper().convertValue(body, AiProjectBatchRequest.class);
        jdbc.update("insert into ai_idempotency_key (user_id, idem_key, request_hash) values (?, ?, ?)",
                bizUserId, "k-12", AiKeyUtils.digest(OaJsonb.write(req)));
        long before = jdbc.queryForObject("select count(*) from prj_project", Long.class);
        ResponseEntity<String> resp = batchRaw(bizKey, "k-12", items);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String out = resp.getBody();
        assertThat(JsonPath.<String>read(out, "$.status")).isEqualTo("FAILED");
        assertThat(code(out)).isEqualTo("AI-0013");
        assertThat(JsonPath.<Boolean>read(out, "$.retryable")).isTrue();
        assertThat(JsonPath.<Object>read(out, "$.data")).isNull();
        assertThat(jdbc.queryForObject("select count(*) from prj_project", Long.class)).isEqualTo(before);
        Map<String, Object> audit = jdbc.queryForMap("select result_status, result_code "
                + "from ai_audit_log order by id desc limit 1");
        assertThat(audit).containsEntry("result_status", "FAILED").containsEntry("result_code", "AI-0013");
    }
    @Test
    void b7SameKeyIsolatedByUserId() {
        Long userIdB = aiProjectUser("aip_biz2", "AIP商务账号2", "business");
        String keyB = aiProjectKey(userIdB, "批量创建测试B");
        aiOkBody(batchRaw(bizKey, "k-7", List.of(item("b7a", "AIP-用户甲"))));
        aiOkBody(batchRaw(keyB, "k-7", List.of(item("b7b", "AIP-用户乙"))));
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name in "
                + "('AIP-用户甲','AIP-用户乙')", Long.class)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key where idem_key = 'k-7'",
                Long.class)).isEqualTo(2L);
    }
    @Test
    void b8StaffWithoutCreatePointForbiddenAndAudited() {
        Long staff = aiProjectUser("aip_staff", "AIP员工", "staff");
        String staffKey = aiProjectKey(staff, "员工批量");
        long before = jdbc.queryForObject("select count(*) from prj_project", Long.class);
        ResponseEntity<String> resp = batchRaw(staffKey, "k-8", List.of(item("b8", "AIP-无点")));
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        String body = resp.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(body)).isEqualTo("AI-0008");
        assertThat(JsonPath.<String>read(body, "$.message")).isEqualTo("无权执行该操作");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
        assertThat(jdbc.queryForObject("select count(*) from prj_project", Long.class)).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key", Long.class)).isZero();
        Map<String, Object> row = jdbc.queryForMap("select operation, result_status, result_code "
                + "from ai_audit_log order by id desc limit 1");
        assertThat(row).containsEntry("operation", "projects.batch-create")
                .containsEntry("result_status", "FORBIDDEN").containsEntry("result_code", "AI-0008");
        assertThat(jdbc.queryForObject("select count(*) from ai_audit_log", Long.class)).isEqualTo(1L);
    }
    @Test
    void b9NameLeakUsesSafeMessageAndBizCodesOnlyCreated() {
        String body = aiOkBody(batchRaw(bizKey, "k-9", List.of(item("b9a", "AIP-正常条"),
                item("b9b", CUSTOMER_NAME + "-泄露"))));
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("PARTIAL_SUCCESS");
        assertThat(code(body)).isEqualTo("AI-0010");
        assertThat(JsonPath.<Integer>read(body, "$.data.created")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.needsInput")).isEqualTo(1);
        List<Map<String, Object>> issues = JsonPath.read(body, "$.data.items[1].issues");
        assertThat(issues.get(0)).containsEntry("field", "name")
                .containsEntry("code", "PROJECT_NAME_CONTAINS_CUSTOMER")
                .containsEntry("message", "项目名称包含客户信息，请改名");
        assertThat(body).doesNotContain(CUSTOMER_NAME).doesNotContain("AIP-C1");
        String projectCode = JsonPath.read(body, "$.data.items[0].projectCode");
        String bizCodes = jdbc.queryForObject("select biz_codes::text from ai_audit_log "
                + "order by id desc limit 1", String.class);
        assertThat(JsonPath.<List<String>>read(bizCodes, "$")).containsExactly(projectCode);
    }
    @Test
    void b10AllInvalidNeedsInputAndZeroCreated() {
        Map<String, Object> bad1 = item("b10a", "AIP-全坏甲");
        bad1.put("pms", List.of());
        Map<String, Object> bad2 = item("b10b", "AIP-全坏乙");
        bad2.put("started", "2026/09/01");
        long before = jdbc.queryForObject("select count(*) from prj_project", Long.class);
        ResponseEntity<String> resp = batchRaw(bizKey, "k-10", List.of(bad1, bad2));
        String body = ai0010Body(resp);
        assertThat(JsonPath.<Integer>read(body, "$.data.created")).isZero();
        assertThat(JsonPath.<Integer>read(body, "$.data.skipped")).isZero();
        assertThat(JsonPath.<Integer>read(body, "$.data.needsInput")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(body, "$.data.failed")).isZero();
        assertThat(jdbc.queryForObject("select count(*) from prj_project", Long.class)).isEqualTo(before);
    }
    @Test
    void b11OuterShapeRejectedWithAi0003() {
        aiAssert0003(batchRaw(bizKey, "k-11", List.of()));
        List<Map<String, Object>> many = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            many.add(new LinkedHashMap<>());
        }
        aiAssert0003(batchRaw(bizKey, "k-11", many));
        HttpHeaders h = bearerHeader(bizKey);
        h.setContentType(MediaType.APPLICATION_JSON);
        h.set("Idempotency-Key", "k-11");
        ResponseEntity<String> raw = rest.exchange(PATH, HttpMethod.POST,
                new HttpEntity<>("{not-json", h), String.class);
        assertThat(raw.getStatusCode().value()).isEqualTo(200);
        aiAssert0003Body(raw.getBody());
    }

    private Map<String, Object> item(String ref, String name) {
        return aiProjectItem(ref, name, customerId, PM_NAME, cs1);
    }

    private ResponseEntity<String> batchRaw(String rawKey, String idemKey,
            List<Map<String, Object>> items) {
        HttpHeaders headers = bearerHeader(rawKey);
        if (idemKey != null) {
            headers.set("Idempotency-Key", idemKey);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items);
        return rest.exchange(PATH, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }
}
