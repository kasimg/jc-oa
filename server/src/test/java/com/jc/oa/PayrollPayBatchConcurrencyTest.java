package com.jc.oa;

import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalRejectedInput;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.service.PayrollApprovalWriteBackNotifier;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 薪酬发放批并发行锁测试 (Ticket 05):
 * 并发直发 / 直发与删除竞态 / 终审通过与驳回回写竞态均经 FOR UPDATE 行锁串行化，
 * 恰好一次成功、另一次返回 SAL-1082，终态严格一致。
 */
@Tag("data-safety")
class PayrollPayBatchConcurrencyTest extends PersonnelFlowTestSupport {

    private static final int YEAR = 2036;
    private static final String NAME_PAY = "CONC-PAY-2036-01";
    private static final String NAME_DEL = "CONC-DEL-2036-02";
    private static final String NAME_WB = "CONC-WB-2036-03";

    @Autowired
    private PayrollApprovalWriteBackNotifier writeBackNotifier;

    @AfterEach
    void cleanupBatches() {
        jdbc.update("delete from hros_sal_payslip where stat_year = ?", YEAR);
        jdbc.update("delete from hros_sal_pay_batch where stat_year = ?", YEAR);
    }

    @Test
    void concurrentPayOnSameBatchProducesOneSuccessAndOneStatusInvalid() throws Exception {
        ensureUser("conc_pay_admin", "并发发薪测试员", "ConcPay123");
        grantAdminRole("conc_pay_admin");
        long batchId = seedBatch(NAME_PAY, 1, 1);
        String s1 = loginSession("conc_pay_admin", "ConcPay123");
        String s2 = loginSession("conc_pay_admin", "ConcPay123");

        List<String> bodies = runTogether(List.of(
                () -> postConcurrent(s1, "/api/payroll/pay-batch/pay", Map.of("id", String.valueOf(batchId))),
                () -> postConcurrent(s2, "/api/payroll/pay-batch/pay", Map.of("id", String.valueOf(batchId)))
        ));

        assertThat(bodies.stream().filter(b -> "OK".equals(code(b))).count())
                .as(bodies.toString()).isEqualTo(1);
        assertThat(bodies.stream().filter(b -> "SAL-1082".equals(code(b))).count())
                .as(bodies.toString()).isEqualTo(1);
        Integer status = jdbc.queryForObject(
                "select status from hros_sal_pay_batch where id = ?", Integer.class, batchId);
        assertThat(status).isEqualTo(3);
    }

    @Test
    void concurrentPayAndDeleteSerializeWithoutMixedState() throws Exception {
        ensureUser("conc_pay_admin", "并发发薪测试员", "ConcPay123");
        grantAdminRole("conc_pay_admin");
        long batchId = seedBatch(NAME_DEL, 2, 1);
        String s1 = loginSession("conc_pay_admin", "ConcPay123");
        String s2 = loginSession("conc_pay_admin", "ConcPay123");

        List<String> bodies = runTogether(List.of(
                () -> postConcurrent(s1, "/api/payroll/pay-batch/pay", Map.of("id", String.valueOf(batchId))),
                () -> postConcurrent(s2, "/api/payroll/pay-batch/delete", Map.of("id", String.valueOf(batchId)))
        ));

        String payCode = code(bodies.get(0));
        String delCode = code(bodies.get(1));
        if ("OK".equals(payCode)) {
            assertThat(delCode).as(bodies.toString()).isEqualTo("SAL-1082");
            Boolean deleted = jdbc.queryForObject(
                    "select deleted from hros_sal_pay_batch where id = ?", Boolean.class, batchId);
            Integer status = jdbc.queryForObject(
                    "select status from hros_sal_pay_batch where id = ?", Integer.class, batchId);
            assertThat(deleted).isFalse();
            assertThat(status).isEqualTo(3);
        } else {
            assertThat(delCode).as(bodies.toString()).isEqualTo("OK");
            assertThat(payCode).as(bodies.toString()).isIn("SAL-1080", "SAL-1081", "SAL-1082");
            Boolean deleted = jdbc.queryForObject(
                    "select deleted from hros_sal_pay_batch where id = ?", Boolean.class, batchId);
            Integer slips = jdbc.queryForObject(
                    "select count(*) from hros_sal_payslip where batch_id = ? and deleted = false",
                    Integer.class, batchId);
            assertThat(deleted).isTrue();
            assertThat(slips).isZero();
        }
    }

    @Test
    void concurrentApproveAndRejectWritebackSerialize() throws Exception {
        long batchId = seedBatch(NAME_WB, 3, 2);
        String ext = "{\"batchId\":\"" + batchId + "\"}";
        ApprovalApprovedInput approvedInput = new ApprovalApprovedInput(
                99001L, ApprovalTypeEnum.SALARY_PAY.code(), 1L,
                null, null, null, null, null, null, ext, "并发测试");
        ApprovalRejectedInput rejectedInput = new ApprovalRejectedInput(
                99001L, ApprovalTypeEnum.SALARY_PAY.code(), 1L, ext, null);

        List<String> outcomes = runTogether(List.of(
                () -> invokeWriteback(() -> writeBackNotifier.onApproved(approvedInput)),
                () -> invokeWriteback(() -> writeBackNotifier.onRejected(rejectedInput))
        ));

        long okCount = outcomes.stream().filter("OK"::equals).count();
        long errCount = outcomes.stream().filter("SAL-1082"::equals).count();
        assertThat(okCount).as(outcomes.toString()).isEqualTo(1);
        assertThat(errCount).as(outcomes.toString()).isEqualTo(1);

        Map<String, Object> row = jdbc.queryForMap(
                "select status, pay_date from hros_sal_pay_batch where id = ?", batchId);
        int status = ((Number) row.get("status")).intValue();
        LocalDate payDate = row.get("pay_date") == null ? null : ((java.sql.Date) row.get("pay_date")).toLocalDate();
        if ("OK".equals(outcomes.get(0))) {
            assertThat(status).isEqualTo(3);
            assertThat(payDate).isNotNull();
        } else {
            assertThat(status).isEqualTo(4);
            assertThat(payDate).isNull();
        }
    }

    private long seedBatch(String name, int month, int status) {
        return jdbc.queryForObject("""
                insert into hros_sal_pay_batch (name, stat_year, stat_month, status, zone, created_at, updated_at, deleted)
                values (?, ?, ?, ?, 0, now(), now(), false) returning id
                """, Long.class, name, YEAR, month, status);
    }

    private static String invokeWriteback(Runnable action) {
        try {
            PayrollZoneHolder.callCross(() -> {
                action.run();
                return null;
            });
            return "OK";
        } catch (BizException ex) {
            return ex.getErrorCode().code();
        }
    }

    private String postConcurrent(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).as(path).isEqualTo(200);
        return resp.getBody();
    }

    private static List<String> runTogether(List<Callable<String>> tasks) throws Exception {
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (Callable<String> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return task.call();
                }));
            }
            ready.await();
            start.countDown();
            List<String> out = new ArrayList<>();
            for (Future<String> future : futures) {
                out.add(future.get());
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }
}
