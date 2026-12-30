package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/**
 * AI 需求跟踪集成测试: 提交人经个人密钥与 OA 查看单号/受理人/状态/流水/留言/反馈;
 * 无关员工即使知道单号也不能查看或操作; 管理员沿用既有改派流程且跟踪结果同步。
 */
class AiDemandTrackTest extends DemandAiTestSupport {

    @Test
    @DisplayName("提交人经个人密钥与 OA 查看单号/受理人/状态/处理记录/留言/验收反馈")
    void submitterTracksViaPersonalKeyAndOa() {
        AiKey key = createAiKey(subCookie, "需求跟踪");
        String created = aiSubmit(key.raw(), "track-1",
                withHandler(aiDemandBody("AI跟踪需求"), handlerId)).getBody();
        assertThat(code(created)).isEqualTo("OK");
        long id = idOf(created);
        String code = dataValue(created, "code");
        runOaFlow(id);

        ResponseEntity<String> resp = aiGet(key.raw(), code);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String track = resp.getBody();
        assertThat(JsonPath.<String>read(track, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(track)).isEqualTo("OK");
        assertTracked(rowOf(track), code, handlerId, HAND_NAME);
        Map<String, Object> audit = lastAudit();
        assertThat(audit).containsEntry("user_id", subId).containsEntry("key_id", key.id())
                .containsEntry("operation", "demands.get")
                .containsEntry("result_status", "SUCCESS").containsEntry("result_code", "OK");
        assertThat(JsonPath.parse((String) audit.get("biz_codes")).read("$", List.class))
                .containsExactly(code);

        Map<String, Object> oaRow = rowOf(detail(subCookie, id));
        assertTracked(oaRow, code, handlerId, HAND_NAME);
        assertThat(codesOf(demandList(subCookie, "mine", null, null, null, 1, 20)))
                .contains(code);
    }

    @Test
    @DisplayName("无关员工即使知道单号也不能查看或操作 (AI 查不到 + OA 不可见/改不动)")
    void unrelatedEmployeeCannotViewOrAct() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "需求隔离");
        String created = aiSubmit(key.raw(), "track-2", aiDemandBody("隔离需求")).getBody();
        long id = idOf(created);
        String code = dataValue(created, "code");
        AiKey outKey = createAiKey(outCookie, "无关跟踪");

        ResponseEntity<String> resp = aiGet(outKey.raw(), code);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String out = resp.getBody();
        assertThat(JsonPath.<String>read(out, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(out)).isEqualTo("AI-0017");
        assertThat(JsonPath.<Object>read(out, "$.data")).isNull();
        assertThat(lastAudit()).containsEntry("user_id", outId).containsEntry("key_id", outKey.id())
                .containsEntry("operation", "demands.get")
                .containsEntry("result_status", "NEEDS_INPUT")
                .containsEntry("result_code", "AI-0017");

        assertThat(code(detail(outCookie, id))).isEqualTo("COMMON-0002");
        assertThat(code(postAs(outCookie, COMMENT,
                Map.of("id", String.valueOf(id), "content", "插话")))).isEqualTo("DEMAND-1002");
        assertThat(code(postAs(outCookie, ACCEPT,
                Map.of("id", String.valueOf(id))))).isEqualTo("DEMAND-1001");
        assertUnchanged(id, 0, 1);
        assertThat(code(aiGet(key.raw(), "XQ-00000000-999").getBody())).isEqualTo("AI-0017");
    }

    @Test
    @DisplayName("管理员沿用既有改派流程: 提交人与新受理人跟踪到新受理人与改派流水")
    void adminReassignUpdatesTrackingForSubmitterAndNewHandler() {
        configureDefaultHandler(defaultAdminId());
        AiKey subKey = createAiKey(subCookie, "改派提交人");
        String created = aiSubmit(subKey.raw(), "track-3", aiDemandBody("AI改派需求")).getBody();
        long id = idOf(created);
        String code = dataValue(created, "code");
        assertThat(code(postAs(mgrCookie, REASSIGN,
                Map.of("id", String.valueOf(id), "handlerId", String.valueOf(handlerId)))))
                .isEqualTo("OK");

        Map<String, Object> subRow = rowOf(aiGet(subKey.raw(), code).getBody());
        assertThat(String.valueOf(subRow.get("handlerUserId"))).isEqualTo(String.valueOf(handlerId));
        assertThat(subRow.get("handlerName")).isEqualTo(HAND_NAME);
        List<Map<String, Object>> logs = listOf(subRow, "logs");
        assertThat(logs).extracting(l -> l.get("action")).containsExactly("submit", "reassign");
        assertThat(logs.get(1).get("adminOverride")).isEqualTo(true);
        assertThat(String.valueOf(logs.get(1).get("operatorUserId")))
                .isEqualTo(String.valueOf(userIdOf(MGR_USER)));

        AiKey handlerKey = createAiKey(handlerCookie, "改派新受理人");
        String handlerTrack = aiGet(handlerKey.raw(), code).getBody();
        assertThat(code(handlerTrack)).isEqualTo("OK");
        assertThat(rowOf(handlerTrack).get("handlerName")).isEqualTo(HAND_NAME);
        assertThat(lastAudit()).containsEntry("user_id", handlerId)
                .containsEntry("key_id", handlerKey.id())
                .containsEntry("operation", "demands.get");
    }

    private void runOaFlow(long id) {
        assertThat(code(postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(id)))))
                .isEqualTo("OK");
        assertThat(code(postAs(handlerCookie, FINISH, Map.of("id", String.valueOf(id),
                "handleNote", "已处理完成", "workload", 2)))).isEqualTo("OK");
        assertThat(code(postAs(subCookie, COMMENT,
                Map.of("id", String.valueOf(id), "content", "补充说明")))).isEqualTo("OK");
        assertThat(code(postAs(handlerCookie, COMMENT,
                Map.of("id", String.valueOf(id), "content", "收到")))).isEqualTo("OK");
        assertThat(code(postAs(subCookie, VERIFY, Map.of("id", String.valueOf(id),
                "ratingSpeed", 4, "ratingProfessional", 5, "ratingCommunication", 4,
                "ratingOverall", 5, "acceptNote", "总体满意")))).isEqualTo("OK");
    }

    private static Map<String, Object> rowOf(String body) {
        return detailRow(body);
    }

    private static void assertTracked(Map<String, Object> row, String code, long handler,
            String handlerName) {
        assertThat(row.get("code")).isEqualTo(code);
        assertThat(String.valueOf(row.get("handlerUserId"))).isEqualTo(String.valueOf(handler));
        assertThat(row.get("handlerName")).isEqualTo(handlerName);
        assertThat(row.get("statusText")).isEqualTo("已完成");
        assertThat(row.get("handleNote")).isEqualTo("已处理完成");
        assertThat(row.get("acceptNote")).isEqualTo("总体满意");
        assertThat(String.valueOf(row.get("ratingAvg"))).isEqualTo("4.5");
        List<Map<String, Object>> logs = listOf(row, "logs");
        assertThat(logs).extracting(l -> l.get("action")).containsExactly(
                "submit", "accept", "finish", "comment", "comment", "verify");
        List<Map<String, Object>> comments = listOf(row, "comments");
        assertThat(comments).extracting(c -> c.get("content"))
                .containsExactly("补充说明", "收到");
    }
}
