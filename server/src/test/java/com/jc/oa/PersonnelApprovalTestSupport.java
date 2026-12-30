package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.base.handler.OaJsonb;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import java.util.List;

/**
 * 人事审批联动测试夹具 (审批完结联动刀 2026-11-04): 在人事流程夹具上补审批动作公共件 ——
 * 沿 current_approver_user_id 指针逐节点审到终局 (链长不敏感, 兼容 V216 空负责人跳段),
 * 审批人 session 缓存 (seed 桩号口令 Approve2026); assertOk/formStatus/postAs/approve 在
 * AttendanceTestSupport 不随本链, 此处单源补齐。
 */
public abstract class PersonnelApprovalTestSupport extends PersonnelFlowTestSupport {

    private static final String SEED_APPROVER_PASSWORD = "Approve2026";

    private final Map<Long, String> officerSessions = new HashMap<>();

    protected static void assertOk(String resp) {
        assertThat(code(resp)).isEqualTo("OK");
    }

    protected String postAs(String session, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, session);
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class)
                .getBody();
    }

    protected String approve(String session, long formId) {
        return postAs(session, "/api/approval/form/approve",
                Map.of("id", String.valueOf(formId), "comment", "同意"));
    }

    protected int formStatus(long formId) {
        return jdbc.queryForObject("select status from hros_approval_form where id = ?",
                Integer.class, formId);
    }

    /** 审批中心独立发起 (人事型 ext 自由透传 employeeId; HIRE 无默认链须显式自选链) */
    protected long applyCenter(int formType, Map<String, Object> ext, String startDate) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("reason", "人事联动集成测试");
        body.put("startDate", startDate);
        body.put("approverUserIds", List.of(String.valueOf(seedApproverId())));
        if (!ext.isEmpty()) {
            body.put("ext", OaJsonb.write(ext));
        }
        String resp = post("/api/approval/form/apply", body);
        assertOk(resp);
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    /** 沿 current_approver_user_id 指针逐节点审到终局 (≤12 步兜底防死循环) */
    protected void approveToEnd(long formId) {
        for (int i = 0; i < 12; i++) {
            Long uid = currentApproverOf(formId);
            if (uid == null) {
                assertThat(formStatus(formId)).as("单据应终局已通过").isEqualTo(2);
                return;
            }
            assertOk(approve(officerSession(uid), formId));
        }
        throw new AssertionError("审批链未在预期步数内终局: form " + formId);
    }

    /** 第一节点驳回 (意见必填) */
    protected void rejectAtFirst(long formId) {
        assertOk(postAs(officerSession(currentApproverOf(formId)),
                "/api/approval/form/reject",
                Map.of("id", String.valueOf(formId), "comment", "测试驳回")));
    }

    private Long currentApproverOf(long formId) {
        return jdbc.queryForObject(
                "select current_approver_user_id from hros_approval_form where id = ?",
                Long.class, formId);
    }

    /** 审批人 session 缓存 (seed 桩号口令 Approve2026; 链上其它账号同查库取号) */
    protected String officerSession(long userId) {
        return officerSessions.computeIfAbsent(userId, id -> {
            String username = jdbc.queryForObject(
                    "select username from sys_user where id = ?", String.class, id);
            return loginSession(username, username.startsWith("seed_apr")
                    ? SEED_APPROVER_PASSWORD : PersonnelFlowTestSupport.SMOKE_PASSWORD);
        });
    }

    protected long seedApproverId() {
        return idOf("select id from sys_user where username = 'seed_apr01'");
    }
}
