package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.ai.AiConstants;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 网关商务退回受控闭环集成测试: 项目检索→申请筛选→预检→幂等执行;
 * 快照漂移/缺失拦截、部分成功、无点/非负责人 403 审计、管理员豁免、同键异体冲突、跨员工隔离与重放。
 */
@SuppressWarnings("unchecked")
class SettleBizReturnAiTest extends BizReturnTestSupport {

    private static final String RESOLVE = "/api/ai/v1/projects/resolve";
    private static final String APPLIES = "/api/ai/v1/settle/applies";
    private static final String PREVIEW = "/api/ai/v1/settle/applies/return-preview";
    private static final String BATCH = "/api/ai/v1/settle/applies/return-batch";
    private static final String OWNER_USER = "br_ai_owner";
    private static final String OWNER_NAME = "链测·" + OWNER_USER;

    private String ownerSession;
    private String ownerKey;
    private Long ownerId;

    @BeforeEach
    void seed() {
        cleanTables("ai_idempotency_key", "ai_audit_log", "ai_api_key");
        insertBizSup(9101, "AI退回供应商甲", "张三");
        insertBizSup(9102, "AI退回供应商乙", "李四");
        insertProject(9101, "PRJ-AI-BR", "AI商务退回项目", "管理员", OWNER_NAME);
        ownerSession = roleSession(OWNER_USER, "business", "[\"act:settle.reject\",\"act:project.tab.biz\"]");
        ownerId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, OWNER_USER);
        ownerKey = createKey(ownerSession, "商务退回密钥");
    }

    @Test
    void endToEndLoopReplaysIdempotentlyAndConflictsOnChangedBody() {
        insertApply(9301, "SA-2612-A01", 9101, "AI退回供应商甲", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        insertApply(9302, "SA-2612-A02", 9102, "AI退回供应商乙", 9101, "2026-12", 3, 1, "镇江嘉创", 3, "600");
        String resolved = aiPost(RESOLVE, Map.of("keyword", "AI商务退回项目"));
        assertThat(JsonPath.<String>read(resolved, "$.data.items[0].projectCode")).isEqualTo("PRJ-AI-BR");
        String listed = aiGet(APPLIES + "?project=PRJ-AI-BR&onlyMyBiz=true");
        List<Map<String, Object>> rows = JsonPath.read(listed, "$.data.rows");
        assertThat(rows).hasSize(2);
        assertThat(rows).anySatisfy(r -> assertThat(r).containsEntry("code", "SA-2612-A01")
                .containsEntry("status", 2).containsEntry("bizReturnable", true));
        assertThat(rows).anySatisfy(r -> assertThat(r).containsEntry("code", "SA-2612-A02")
                .containsEntry("status", 3).containsEntry("bizReturnable", true));
        Map<String, Object> req = body("调价退回", true, List.of(
                item("SA-2612-A01", 2, 1), item("SA-2612-A02", 3, 1)));
        String preview = aiPost(PREVIEW, req);
        assertThat(JsonPath.<String>read(preview, "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<String>read(preview, "$.code")).isEqualTo("OK");
        ResponseEntity<String> first = aiBatch(ownerKey, "idem-e2e", req);
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(first.getBody(), "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<String>read(first.getBody(), "$.data.result")).isEqualTo("ALL_SUCCESS");
        assertReturned(9301, "调价退回");
        assertReturned(9302, "调价退回");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_step where apply_id in (9301,9302) "
                + "and node = '商务退回' and operator_name = ?", Long.class, OWNER_NAME)).isEqualTo(2L);
        long supplierMsgs = jdbc.queryForObject("select count(*) from sys_message "
                + "where msg_type = 'settle_biz_returned'", Long.class);
        long stepCount = jdbc.queryForObject("select count(*) from settle_apply_step", Long.class);
        Map<String, Object> audit = lastAudit();
        assertThat(audit).containsEntry("user_id", ownerId)
                .containsEntry("operation", "settle.applies.return-batch")
                .containsEntry("result_status", "SUCCESS").containsEntry("result_code", "OK");
        assertThat(audit.get("biz_codes").toString()).contains("SA-2612-A01").contains("SA-2612-A02");

        assertReplayConflictAndNoDuplicate(ownerKey, req, first, stepCount, supplierMsgs);
    }

    private void assertReplayConflictAndNoDuplicate(String key, Map<String, Object> req,
            ResponseEntity<String> first, long stepCount, long supplierMsgs) {
        ResponseEntity<String> replay = aiBatch(key, "idem-e2e", req);
        assertThat(replay.getBody()).isEqualTo(first.getBody());
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_step", Long.class))
                .isEqualTo(stepCount);
        assertThat(jdbc.queryForObject("select count(*) from sys_message "
                + "where msg_type = 'settle_biz_returned'", Long.class)).isEqualTo(supplierMsgs);
        assertThat(lastAudit()).containsEntry("operation", "settle.applies.return-batch.replay")
                .containsEntry("result_status", "SUCCESS");
        ResponseEntity<String> conflict = aiBatch(key, "idem-e2e",
                body("改过的原因", true, List.of(item("SA-2612-A01", 2, 1))));
        assertThat(JsonPath.<String>read(conflict.getBody(), "$.code")).isEqualTo("AI-0012");
        assertThat(lastAudit()).containsEntry("operation", "settle.applies.return-batch")
                .containsEntry("result_status", "NEEDS_INPUT").containsEntry("result_code", "AI-0012");
    }

    @Test
    void snapshotMismatchPartialSuccessAndMissingSnapshotRejected() {
        insertApply(9311, "SA-2612-A11", 9101, "AI退回供应商甲", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        insertApply(9312, "SA-2612-A12", 9102, "AI退回供应商乙", 9101, "2026-12", 1, 1, "镇江嘉创", 3, "600");
        jdbc.update("update settle_apply set status = 3 where id = 9311");
        Map<String, Object> req = body("调价退回", true, List.of(
                item("SA-2612-A11", 2, 1), item("SA-2612-A12", 1, 1)));
        ResponseEntity<String> resp = aiBatch(ownerKey, "idem-drift", req);
        assertThat(JsonPath.<String>read(resp.getBody(), "$.status")).isEqualTo("PARTIAL_SUCCESS");
        assertThat(JsonPath.<String>read(resp.getBody(), "$.data.result")).isEqualTo("PARTIAL_SUCCESS");
        assertThat(JsonPath.<Integer>read(resp.getBody(), "$.data.successCount")).isEqualTo(1);
        List<Map<String, Object>> units = JsonPath.read(resp.getBody(), "$.data.units");
        Map<String, Object> drifted = units.stream().filter(u -> "SA-2612-A11".equals(u.get("batchKey")))
                .findFirst().orElseThrow();
        assertThat(drifted).containsEntry("success", false).containsEntry("blockCode", "SNAPSHOT_MISMATCH");
        assertThat(jdbc.queryForObject("select status from settle_apply where id = 9311", Integer.class))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject("select status from settle_apply where id = 9312", Integer.class))
                .isEqualTo(6);

        insertApply(9313, "SA-2612-A13", 9101, "AI退回供应商甲", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        ResponseEntity<String> missing = aiBatch(ownerKey, "idem-nosnap",
                body("调价退回", true, List.of(Map.of("id", "SA-2612-A13"))));
        assertThat(JsonPath.<String>read(missing.getBody(), "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(JsonPath.<String>read(missing.getBody(), "$.code")).isEqualTo("AI-0003");
        assertThat(jdbc.queryForObject("select status from settle_apply where id = 9313", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key where idem_key = ?",
                Long.class, "idem-nosnap")).isZero();
    }

    @Test
    void permissionsAdminExemptionAndCrossUserIsolation() {
        insertApply(9321, "SA-2612-A21", 9101, "AI退回供应商甲", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        insertApply(9322, "SA-2612-A22", 9102, "AI退回供应商乙", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        Map<String, Object> req = body("调价退回", true, List.of(item("SA-2612-A21", 2, 1)));

        String noPointSession = roleSession("br_ai_nopoint", "business", "[]");
        String noPointKey = createKey(noPointSession, "无权密钥");
        ResponseEntity<String> denied = aiPostKey(noPointKey, PREVIEW, req);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(JsonPath.<String>read(denied.getBody(), "$.code")).isEqualTo("AI-0008");
        assertThat(lastAudit()).containsEntry("operation", "settle.applies.return-preview")
                .containsEntry("result_status", "FORBIDDEN").containsEntry("result_code", "AI-0008");
        assertThat(aiBatchKey(noPointKey, "idem-denied", req).getStatusCode().value()).isEqualTo(403);

        String otherSession = roleSession("br_ai_other", "business", "[\"act:settle.reject\",\"act:project.tab.all\"]");
        String otherKey = createKey(otherSession, "非负责人密钥");
        ResponseEntity<String> notOwner = aiPostKey(otherKey, PREVIEW, req);
        assertThat(notOwner.getStatusCode().value()).isEqualTo(403);
        assertThat(JsonPath.<String>read(notOwner.getBody(), "$.code")).isEqualTo("AI-0008");
        assertThat(lastAudit()).containsEntry("operation", "settle.applies.return-preview")
                .containsEntry("result_status", "FORBIDDEN");

        String adminKey = createKey(cookie, "管理员密钥");
        Map<String, Object> adminReq = body("调价退回", true, List.of(item("SA-2612-A22", 2, 1)));
        ResponseEntity<String> adminOk = aiBatchKey(adminKey, "idem-shared", adminReq);
        assertThat(JsonPath.<String>read(adminOk.getBody(), "$.status")).isEqualTo("SUCCESS");
        assertThat(jdbc.queryForObject("select operator_name from settle_apply_step where apply_id = 9322",
                String.class)).isEqualTo(SMOKE_NAME);
        assertThat(lastAudit()).containsEntry("operation", "settle.applies.return-batch")
                .containsEntry("user_id", smokeUserId);
        ResponseEntity<String> ownerOk = aiBatch(ownerKey, "idem-shared", req);
        assertThat(JsonPath.<String>read(ownerOk.getBody(), "$.status")).isEqualTo("SUCCESS");
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key where idem_key = ?",
                Long.class, "idem-shared")).isEqualTo(2L);
    }

    private void assertReturned(long id, String note) {
        Map<String, Object> row = jdbc.queryForMap("select status, version, remark, reject_note "
                + "from settle_apply where id = ?", id);
        assertThat(row).containsEntry("status", 6).containsEntry("version", 2)
                .containsEntry("remark", note).containsEntry("reject_note", note);
    }

    private String aiPost(String path, Object body) {
        ResponseEntity<String> resp = aiPostKey(ownerKey, path, body);
        assertThat(resp.getStatusCode().value()).as(path).isEqualTo(200);
        return resp.getBody();
    }

    private ResponseEntity<String> aiPostKey(String rawKey, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, bearer(rawKey)), String.class);
    }

    private String aiGet(String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(bearer(ownerKey)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private ResponseEntity<String> aiBatch(String rawKey, String idemKey, Object body) {
        ResponseEntity<String> resp = aiBatchKey(rawKey, idemKey, body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp;
    }

    private ResponseEntity<String> aiBatchKey(String rawKey, String idemKey, Object body) {
        HttpHeaders headers = bearer(rawKey);
        headers.set(AiConstants.IDEMPOTENCY_HEADER, idemKey);
        return rest.exchange(BATCH, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private String createKey(String session, String name) {
        String body = postAs(session, "/api/aiKeys/create", Map.of("name", name, "ttlDays", 90));
        assertThat(code(body)).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.key", String.class);
    }

    private static HttpHeaders bearer(String raw) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(AiConstants.HEADER_AUTHORIZATION, AiConstants.BEARER_PREFIX + raw);
        return headers;
    }

    private Map<String, Object> lastAudit() {
        return jdbc.queryForMap("select user_id, key_id, operation, result_status, result_code, "
                + "error_reason, biz_codes::text as biz_codes from ai_audit_log "
                + "order by id desc limit 1");
    }

    private static Map<String, Object> item(String id, int status, int version) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("expectedStatus", status);
        out.put("expectedVersion", version);
        return out;
    }

    private static Map<String, Object> body(String reason, boolean communicated,
            List<Map<String, Object>> items) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("reason", reason);
        out.put("communicatedWithSupplier", communicated);
        out.put("items", items);
        return out;
    }
}
