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
import org.springframework.http.ResponseEntity;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 网关校验缺陷回归 (计划档 §3.1 A1–A4/A6–A8): 日期倒挂逐项 issue、null 条目逐项 issue
 * 与幂等不毒化、Unicode 空白归一化、数字 name 宽松转字符串。
 */
class AiProjectValidationFixTest extends AiTestSupport {

    private static final String PREVIEW = "/api/ai/v1/projects/preview";
    private static final String BATCH = "/api/ai/v1/projects/batch-create";
    private static final String CUSTOMER_NAME = "AIP校验修复客户A";
    private static final String PM_NAME = "AIV项目负责人";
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
        bizKey = aiProjectKey(bizUserId, "校验修复测试");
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
    void a1InvertedPeriodReturnsPerItemIssueNotSystemError() {
        Map<String, Object> item = item("a1", "AIP-日期倒挂");
        item.put("started", "2026-12-31");
        item.put("deadline", "2026-12-01");
        String body = ai0010Body(aiProjectPreview(bizKey, List.of(item)));
        Map<String, Object> out = aiItemAt(body, 0);
        assertThat(out).containsEntry("status", "NEEDS_INPUT").containsEntry("code", "INVALID_INPUT")
                .containsEntry("message", "开始日期不能晚于截止日期")
                .containsEntry("retryable", false);
        Map<String, Object> issue = aiIssue(aiIssues(body), "deadline", "INVALID_INPUT");
        assertThat(issue).containsEntry("message", "开始日期不能晚于截止日期");
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name = 'AIP-日期倒挂'",
                Long.class)).isZero();
    }

    @Test
    void a2NullItemPreviewReturnsPerItemIssueNot500() {
        List<Map<String, Object>> items = new ArrayList<>();
        items.add(item("a2", "AIP-同批正常条"));
        items.add(null);
        ResponseEntity<String> resp = aiProjectPreview(bizKey, items);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = ai0010Body(resp);
        assertThat(JsonPath.<Integer>read(body, "$.data.total")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(body, "$.data.ready")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.needsInput")).isEqualTo(1);
        Map<String, Object> out = aiItemAt(body, 1);
        assertThat(out.get("sourceRef")).isNull();
        assertThat(out).containsEntry("status", "NEEDS_INPUT").containsEntry("code", "INVALID_INPUT")
                .containsEntry("message", "条目不能为空").containsEntry("retryable", false);
        Map<String, Object> issue = aiIssue(JsonPath.read(body, "$.data.items[1].issues"),
                "item", "INVALID_INPUT");
        assertThat(issue).containsEntry("message", "条目不能为空");
    }

    @Test
    void a3NullItemBatchSnapshotsAndReplayNotPoisoned() {
        List<Map<String, Object>> items = new ArrayList<>();
        items.add(null);
        ResponseEntity<String> first = batchRaw(bizKey, "k-a3", items);
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        String body = ai0010Body(first);
        Map<String, Object> out = aiItemAt(body, 0);
        assertThat(out.get("sourceRef")).isNull();
        assertThat(out).containsEntry("status", "NEEDS_INPUT").containsEntry("code", "INVALID_INPUT")
                .containsEntry("message", "条目不能为空");
        aiAssertHasIssue(JsonPath.read(body, "$.data.items[0].issues"), "item", "INVALID_INPUT");
        String snapshot = jdbc.queryForObject("select response_json from ai_idempotency_key "
                + "where user_id = ? and idem_key = 'k-a3'", String.class, bizUserId);
        assertThat(snapshot).isNotBlank();
        ResponseEntity<String> second = batchRaw(bizKey, "k-a3", items);
        assertThat(second.getStatusCode().value()).isEqualTo(200);
        assertThat(second.getBody()).isEqualTo(body);
        assertThat(second.getBody()).doesNotContain("AI-0013");
    }

    @Test
    void a4UnicodeBlankNamesRejectedAsRequired() {
        for (String blank : List.of(" ", "​", "‍", "﻿", "　", "  ​ ")) {
            String body = ai0010Body(aiProjectPreview(bizKey,
                    List.of(item("a4", blank))));
            Map<String, Object> issue = aiIssue(aiIssues(body), "name", "INVALID_INPUT");
            assertThat(issue).containsEntry("message", "项目名称为必填");
        }
    }

    @Test
    void a8EqualDatesAccepted() {
        Map<String, Object> item = item("a8", "AIP-同日起止");
        item.put("started", "2026-12-01");
        item.put("deadline", "2026-12-01");
        String body = aiOkBody(aiProjectPreview(bizKey, List.of(item)));
        assertThat(aiItemAt(body, 0)).containsEntry("status", "READY");
    }

    @Test
    void a6NumericNameCoercedToText() {
        Map<String, Object> item = item("a6", "占位");
        item.put("name", 123);
        String body = aiOkBody(aiProjectPreview(bizKey, List.of(item)));
        assertThat(aiItemAt(body, 0)).containsEntry("status", "READY");
    }

    @Test
    void a7UnicodeEdgeNameTrimmedBeforeCreate() {
        String body = aiOkBody(batchRaw(bizKey, "k-a7",
                List.of(item("a7", "  AIP-归一化项目​﻿ "))));
        assertThat(JsonPath.<String>read(body, "$.data.items[0].status")).isEqualTo("CREATED");
        assertThat(jdbc.queryForObject("select name from prj_project where name = 'AIP-归一化项目'",
                String.class)).isEqualTo("AIP-归一化项目");
    }

    private Map<String, Object> item(String ref, String name) {
        return aiProjectItem(ref, name, customerId, PM_NAME, cs1);
    }

    private ResponseEntity<String> batchRaw(String rawKey, String idemKey,
            List<Map<String, Object>> items) {
        HttpHeaders headers = bearerHeader(rawKey);
        headers.set("Idempotency-Key", idemKey);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items);
        return rest.exchange(BATCH, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }
}
