package com.jc.oa;

import com.jc.oa.hros.approval.enums.ApprovalNodeKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalSignModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalStatusEnum;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 审批推进/驳回/撤销并发互斥真 PG 集成测试 (ticket 06 / ADR 0024):
 * approve/reject/undo 写事务须对 hros_approval_form 主行加 FOR UPDATE 并在锁内重读状态与节点链。
 */
@Tag("data-safety")
class ApprovalConcurrencyTest extends OaIntegrationTest {

    private static final String PWD = "ApprConc123";
    private static final String APPROVE_URL = "/api/approval/form/approve";
    private static final String REJECT_URL = "/api/approval/form/reject";
    private static final String UNDO_URL = "/api/approval/form/undo";

    private long applicantId;
    private long approverAId;
    private long approverBId;
    private String applicantCookie;
    private String approverACookie;
    private String approverBCookie;

    @BeforeEach
    void setupUsers() {
        applicantId = ensureUser("appr_conc_app", "并发申请人", PWD);
        approverAId = ensureUser("appr_conc_a", "并发审批甲", PWD);
        approverBId = ensureUser("appr_conc_b", "并发审批乙", PWD);
        grantAdminRole("appr_conc_app");
        grantAdminRole("appr_conc_a");
        grantAdminRole("appr_conc_b");
        applicantCookie = loginSession("appr_conc_app", PWD);
        approverACookie = loginSession("appr_conc_a", PWD);
        approverBCookie = loginSession("appr_conc_b", PWD);
    }

    @Test
    @DisplayName("并发双击同意同一单人节点: 恰好一次成功, 终态已通过且只发一条终局通知")
    void concurrentDoubleApproveOnSingleNode() throws Exception {
        long formId = seedSingleNodeForm("双击同意测试");
        long msgFloor = messageFloor();
        String s1 = loginSession("appr_conc_a", PWD);
        String s2 = loginSession("appr_conc_a", PWD);

        List<String> bodies = runTogether(List.of(
                () -> postAs(s1, APPROVE_URL, Map.of("id", String.valueOf(formId), "comment", "同意1")),
                () -> postAs(s2, APPROVE_URL, Map.of("id", String.valueOf(formId), "comment", "同意2"))));

        long okCount = bodies.stream().filter(b -> "OK".equals(code(b))).count();
        long rejectedCount = bodies.stream().filter(b -> !"OK".equals(code(b))).count();
        assertThat(okCount).as(bodies.toString()).isEqualTo(1);
        assertThat(rejectedCount).as(bodies.toString()).isEqualTo(1);
        assertThat(formStatus(formId)).isEqualTo(ApprovalStatusEnum.APPROVED.code());
        assertThat(finishedNotifyCount(applicantId, msgFloor)).isEqualTo(1);
    }

    @Test
    @DisplayName("或签双人同时审批: 恰好一人成功生效, 终态已通过且只发一条终局通知")
    void concurrentAnySignApprove() throws Exception {
        long formId = seedAnySignForm("或签并发测试");
        long msgFloor = messageFloor();

        List<String> bodies = runTogether(List.of(
                () -> postAs(approverACookie, APPROVE_URL, Map.of("id", String.valueOf(formId), "comment", "甲同意")),
                () -> postAs(approverBCookie, APPROVE_URL, Map.of("id", String.valueOf(formId), "comment", "乙同意"))));

        long okCount = bodies.stream().filter(b -> "OK".equals(code(b))).count();
        assertThat(okCount).as(bodies.toString()).isEqualTo(1);
        assertThat(formStatus(formId)).isEqualTo(ApprovalStatusEnum.APPROVED.code());
        assertThat(finishedNotifyCount(applicantId, msgFloor)).isEqualTo(1);
    }

    @Test
    @DisplayName("审批与撤销并发: 恰好一方成功, 终态为已通过或已撤销, 不得双重生效")
    void concurrentApproveAndUndo() throws Exception {
        long formId = seedSingleNodeForm("审批撤销并发测试");
        long msgFloor = messageFloor();

        List<String> bodies = runTogether(List.of(
                () -> postAs(approverACookie, APPROVE_URL, Map.of("id", String.valueOf(formId), "comment", "同意")),
                () -> postAs(applicantCookie, UNDO_URL, Map.of("id", String.valueOf(formId), "reason", "不请了"))));

        long okCount = bodies.stream().filter(b -> "OK".equals(code(b))).count();
        assertThat(okCount).as(bodies.toString()).isEqualTo(1);
        int status = formStatus(formId);
        if (status == ApprovalStatusEnum.APPROVED.code()) {
            assertThat(finishedNotifyCount(applicantId, msgFloor)).isEqualTo(1);
        } else {
            assertThat(status).isEqualTo(ApprovalStatusEnum.CANCELLED.code());
            assertThat(finishedNotifyCount(applicantId, msgFloor)).isZero();
        }
    }

    @Test
    @DisplayName("同意与驳回并发: 恰好一方成功, 终态为已通过或已驳回且只发一条终局通知")
    void concurrentApproveAndReject() throws Exception {
        long formId = seedSingleNodeForm("同意驳回并发测试");
        long msgFloor = messageFloor();

        List<String> bodies = runTogether(List.of(
                () -> postAs(approverACookie, APPROVE_URL, Map.of("id", String.valueOf(formId), "comment", "同意")),
                () -> postAs(approverACookie, REJECT_URL, Map.of("id", String.valueOf(formId), "comment", "驳回原因"))));

        long okCount = bodies.stream().filter(b -> "OK".equals(code(b))).count();
        assertThat(okCount).as(bodies.toString()).isEqualTo(1);
        assertThat(formStatus(formId)).isIn(
                ApprovalStatusEnum.APPROVED.code(),
                ApprovalStatusEnum.REJECTED.code());
        assertThat(finishedNotifyCount(applicantId, msgFloor)).isEqualTo(1);
    }

    private long seedSingleNodeForm(String reason) {
        Long formId = jdbc.queryForObject("""
                insert into hros_approval_form (form_type, status, applicant_user_id, reason, current_seq)
                values (10, 1, ?, ?, 1) returning id
                """, Long.class, applicantId, reason);
        Long stepId = jdbc.queryForObject("""
                insert into hros_approval_step (form_id, seq, approver_user_id, sign_mode, node_kind)
                values (?, 1, ?, ?, ?) returning id
                """, Long.class, formId, approverAId,
                ApprovalSignModeEnum.SEQUENCE.code(), ApprovalNodeKindEnum.APPROVER.code());
        jdbc.update("""
                update hros_approval_form set current_step_id = ?, current_approver_user_id = ?
                 where id = ?
                """, stepId, approverAId, formId);
        return formId;
    }

    private long seedAnySignForm(String reason) {
        Long formId = jdbc.queryForObject("""
                insert into hros_approval_form (form_type, status, applicant_user_id, reason, current_seq)
                values (10, 1, ?, ?, 1) returning id
                """, Long.class, applicantId, reason);
        jdbc.update("""
                insert into hros_approval_step (form_id, seq, approver_user_id, sign_mode, node_kind)
                values (?, 1, ?, ?, ?), (?, 1, ?, ?, ?)
                """,
                formId, approverAId, ApprovalSignModeEnum.ANY.code(), ApprovalNodeKindEnum.APPROVER.code(),
                formId, approverBId, ApprovalSignModeEnum.ANY.code(), ApprovalNodeKindEnum.APPROVER.code());
        return formId;
    }

    private int formStatus(long formId) {
        return jdbc.queryForObject("select status from hros_approval_form where id = ?",
                Integer.class, formId);
    }

    private long messageFloor() {
        return jdbc.queryForObject("select coalesce(max(id), 0) from sys_message", Long.class);
    }

    private long finishedNotifyCount(long receiverUserId, long floor) {
        return jdbc.queryForObject(
                "select count(*) from sys_message where receiver_id = ? and id > ?",
                Long.class, receiverUserId, floor);
    }

    private String postAs(String sessionCookie, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(sessionCookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private static List<String> runTogether(List<Callable<String>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        for (Callable<String> task : tasks) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return task.call();
            }));
        }
        ready.await();
        go.countDown();
        List<String> results = new ArrayList<>();
        try {
            for (Future<String> future : futures) {
                results.add(future.get());
            }
        } finally {
            pool.shutdownNow();
        }
        return results;
    }
}
