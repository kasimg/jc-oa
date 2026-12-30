package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.base.OaTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 需求管理边界与规则面 (切片3): 必填矩阵 1004~1009/1013 / 非法迁移穷举 (状态与流水零变化)
 * / 同日并发取号不重复 (撞唯一重试)。
 *
 * <p>每个失败用例都断言状态与流水零变化 —— 「不落半行」不变量; 并发用例以同会话四线程
 * 同时提交, 断言单号互异且全部为 XQ-YYYYMMDD-NNN。</p>
 */
class DemandEdgeFlowTest extends DemandTestSupport {

    @Autowired
    private PlatformTransactionManager txManager;

    @Test
    @DisplayName("必填矩阵: 1004 处理说明 / 1005 工作量 / 1006 评分 / 1007 理由 / 1008 分类 / 1009 受理人 / 1013 留言")
    void requiredFieldMatrix() {
        assertThat(code(postAs(subCookie, CREATE, createBodyWithout("category"))))
                .isEqualTo("DEMAND-1008");
        assertThat(code(postAs(subCookie, CREATE, createBodyWithout("handlerId"))))
                .isEqualTo("DEMAND-1009");
        ensureDisabledHandler();
        assertThat(code(postAs(subCookie, CREATE, createBody("停用受理人", userIdOf("demand_disabled")))))
                .isEqualTo("DEMAND-1009");

        long id = idOf(create(subCookie, "矩阵需求", handlerId));
        postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(id)));
        assertThat(code(postAs(handlerCookie, FINISH,
                Map.of("id", String.valueOf(id), "workload", 2)))).isEqualTo("DEMAND-1004");
        assertThat(code(postAs(handlerCookie, FINISH,
                Map.of("id", String.valueOf(id), "handleNote", "有说明")))).isEqualTo("DEMAND-1005");
        postAs(handlerCookie, FINISH,
                Map.of("id", String.valueOf(id), "handleNote", "有说明", "workload", 3));
        assertThat(code(postAs(subCookie, VERIFY, Map.of("id", String.valueOf(id),
                "ratingSpeed", 5, "ratingProfessional", 5, "ratingCommunication", 5))))
                .isEqualTo("DEMAND-1006");
        assertThat(code(postAs(subCookie, RETURN, Map.of("id", String.valueOf(id)))))
                .isEqualTo("DEMAND-1007");
        assertThat(statusOf(id)).isEqualTo(2);
        assertThat(logCount(id)).isEqualTo(3);

        long pending = idOf(create(subCookie, "缺理由需求", handlerId));
        assertThat(code(postAs(subCookie, CANCEL, Map.of("id", String.valueOf(pending)))))
                .isEqualTo("DEMAND-1007");
        assertThat(code(postAs(handlerCookie, REJECT, Map.of("id", String.valueOf(pending)))))
                .isEqualTo("DEMAND-1007");
        assertUnchanged(pending, 0, 1);

        long commentDemand = idOf(create(subCookie, "留言需求", handlerId));
        assertThat(code(postAs(subCookie, COMMENT,
                Map.of("id", String.valueOf(commentDemand), "content", " ")))).isEqualTo("DEMAND-1013");
        assertThat(code(postAs(subCookie, COMMENT, Map.of("id", String.valueOf(commentDemand),
                "content", "x".repeat(1001))))).isEqualTo("DEMAND-1013");
        assertUnchanged(commentDemand, 0, 1);
    }

    @Test
    @DisplayName("非法迁移穷举: 0/1/2 态错位动作一律 1002 且状态/流水零变化")
    void illegalTransitionsRejectedWithoutSideEffects() {
        long pending = idOf(create(subCookie, "穷举待受理", handlerId));
        assertIllegal(pending, 0, 1, subCookie, FINISH, "handleNote", "x", "workload", 2);
        assertIllegal(pending, 0, 1, subCookie, VERIFY, "ratingSpeed", 3);
        assertIllegal(pending, 0, 1, subCookie, RETURN, "reason", "x");

        long processing = idOf(create(subCookie, "穷举处理中", handlerId));
        postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(processing)));
        assertIllegal(processing, 1, 2, handlerCookie, ACCEPT);
        assertIllegal(processing, 1, 2, handlerCookie, REJECT, "reason", "x");
        assertIllegal(processing, 1, 2, subCookie, CANCEL, "reason", "x");
        assertIllegal(processing, 1, 2, subCookie, VERIFY, "ratingSpeed", 3);
        assertIllegal(processing, 1, 2, subCookie, RETURN, "reason", "x");

        long waiting = idOf(create(subCookie, "穷举待验收", handlerId));
        postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(waiting)));
        postAs(handlerCookie, FINISH,
                Map.of("id", String.valueOf(waiting), "handleNote", "完成", "workload", 1));
        assertIllegal(waiting, 2, 3, handlerCookie, ACCEPT);
        assertIllegal(waiting, 2, 3, handlerCookie, REJECT, "reason", "x");
        assertIllegal(waiting, 2, 3, handlerCookie, FINISH, "handleNote", "x", "workload", 1);
        assertIllegal(waiting, 2, 3, mgrCookie, REASSIGN, "handlerId", String.valueOf(outId));
    }

    @Test
    @DisplayName("单号: 同日并发提交不重复 (撞唯一重试), 全为 XQ-YYYYMMDD-NNN")
    void concurrentSubmitsKeepCodesUnique() throws Exception {
        int threads = 4;
        CyclicBarrier barrier = new CyclicBarrier(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                String title = "并发需求" + i;
                futures.add(pool.submit(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    return postAs(subCookie, CREATE, createBody(title, handlerId));
                }));
            }
            List<String> codes = new ArrayList<>();
            for (Future<String> future : futures) {
                String body = future.get(30, TimeUnit.SECONDS);
                assertThat(code(body)).isEqualTo("OK");
                codes.add(dataValue(body, "code"));
            }
            assertThat(codes).doesNotHaveDuplicates().allMatch(c -> c.matches("XQ-\\d{8}-\\d{3}"));
            assertThat(jdbc.queryForObject("select count(distinct code) from demand_main", Integer.class))
                    .isEqualTo(threads);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("撞号重试: 并发事务先占当日 001, 提交读到旧 max 后撞唯一 → 存档点回滚取 002")
    void collidedCodeRetriesInsideTransaction() throws Exception {
        String day = OaTime.YYYYMMDD.format(OaTime.today());
        String first = "XQ-" + day + "-001";
        CountDownLatch staged = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> holder = pool.submit(() -> {
                new TransactionTemplate(txManager).executeWithoutResult(status -> {
                    insertDemand(first, "占号需求", null, "默认", outId, OUT_NAME, handlerId,
                            HAND_NAME, 0, null);
                    staged.countDown();
                    awaitQuietly(release);
                });
            });
            assertThat(staged.await(10, TimeUnit.SECONDS)).isTrue();
            Future<String> submit = pool.submit(
                    () -> postAs(subCookie, CREATE, createBody("撞号需求", handlerId)));
            Thread.sleep(500);
            release.countDown();
            String body = submit.get(30, TimeUnit.SECONDS);
            holder.get(30, TimeUnit.SECONDS);
            assertThat(code(body)).isEqualTo("OK");
            assertThat(dataValue(body, "code")).isEqualTo("XQ-" + day + "-002");
            assertThat(jdbc.queryForObject("select count(*) from demand_main where code = ?",
                    Integer.class, dataValue(body, "code"))).isEqualTo(1);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    private void ensureDisabledHandler() {
        ensureUser("demand_disabled", "停用受理人", PASSWORD);
        jdbc.update("update sys_user set status = 1 where username = 'demand_disabled'");
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}