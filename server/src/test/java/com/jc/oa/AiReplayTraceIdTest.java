package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 批量创建幂等重放 traceId 对齐测试 (计划档 §3.1 A1–A3):
 * 首次头体同值; 重放响应体逐字节取首次快照且响应头 X-Trace-Id 取快照 traceId; 异体不改快照。
 */
class AiReplayTraceIdTest extends AiTestSupport {

    private static final String PATH = "/api/ai/v1/projects/batch-create";
    private static final String TRACE_HEADER = "X-Trace-Id";
    private static final String CUSTOMER_NAME = "重放客户A";
    private static final String PM_NAME = "AIP重放负责人";
    private Long bizUserId;
    private String bizKey;
    private String customerId;
    private String cs1;

    @BeforeEach
    void setUp() {
        aiProjectClean();
        aiProjectDictStubs();
        aiProjectGrantBusinessCreate();
        bizUserId = aiProjectUser("aip_rep", "AIP重放账号", "business");
        bizKey = aiProjectKey(bizUserId, "重放测试");
        Long pmUserId = aiProjectUser("aip_rep_pm", PM_NAME, "business");
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, work_status, hire_date, sys_user_id) "
                + "values ('AIP-REP-PM', ?, 1, 2, current_date - 30, ?)", PM_NAME, pmUserId);
        aiProjectUser("aip_rep_pa", "AIP重放助理", "pa");
        customerId = aiProjectCustomer("AIP-RC1", CUSTOMER_NAME, "商务甲");
        cs1 = aiProjectStage("AIP-重放阶段一", List.of("AIP-标注"), 1);
    }

    @AfterEach
    void tearDown() {
        aiProjectClean();
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = 'business')");
    }

    @Test
    void a1FirstCallBodyAndHeaderShareTraceIdAndAuditedOnce() {
        ResponseEntity<String> resp = batchRaw("k-a1", List.of(item("a1", "AIP-首次重放")), "t1");
        String body = aiOkBody(resp);
        assertThat(JsonPath.<String>read(body, "$.traceId")).isEqualTo("t1");
        assertThat(resp.getHeaders().getFirst(TRACE_HEADER)).isEqualTo("t1");
        assertThat(jdbc.queryForObject("select count(*) from ai_audit_log", Long.class)).isEqualTo(1L);
    }

    @Test
    void a2ReplayBodyAndHeaderUseSnapshotTraceIdNotCurrentHeader() {
        List<Map<String, Object>> items = List.of(item("a2", "AIP-重放同体"));
        ResponseEntity<String> first = batchRaw("k-a2", items, "t1");
        String firstBody = aiOkBody(first);
        assertThat(JsonPath.<String>read(firstBody, "$.traceId")).isEqualTo("t1");

        ResponseEntity<String> replay = batchRaw("k-a2", items, "t2");
        String replayBody = aiOkBody(replay);
        assertThat(replayBody).isEqualTo(firstBody);
        assertThat(JsonPath.<String>read(replayBody, "$.traceId")).isEqualTo("t1");
        assertThat(replay.getHeaders().getFirst(TRACE_HEADER)).isEqualTo("t1")
                .isNotEqualTo("t2");
        assertThat(jdbc.queryForObject("select count(*) from ai_audit_log", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name = 'AIP-重放同体'",
                Long.class)).isEqualTo(1L);
    }

    @Test
    void a3DifferentBodyConflictsAndKeepsSnapshot() {
        aiOkBody(batchRaw("k-a3", List.of(item("a3a", "AIP-异体甲")), "t1"));
        String before = jdbc.queryForObject("select response_json from ai_idempotency_key "
                + "where user_id = ? and idem_key = 'k-a3'", String.class, bizUserId);
        ResponseEntity<String> resp = batchRaw("k-a3", List.of(item("a3b", "AIP-异体乙")), "t2");
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo("AI-0012");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
        assertThat(jdbc.queryForObject("select response_json from ai_idempotency_key "
                + "where user_id = ? and idem_key = 'k-a3'", String.class, bizUserId)).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name = 'AIP-异体乙'",
                Long.class)).isZero();
    }

    private Map<String, Object> item(String ref, String name) {
        return aiProjectItem(ref, name, customerId, PM_NAME, cs1);
    }

    private ResponseEntity<String> batchRaw(String idemKey, List<Map<String, Object>> items,
            String traceId) {
        HttpHeaders headers = bearerHeader(bizKey);
        headers.set("Idempotency-Key", idemKey);
        headers.set(TRACE_HEADER, traceId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items);
        return rest.exchange(PATH, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }
}
