package com.jc.oa;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商门户并发互斥真 PG 集成测试 (ticket 06 / ADR 0024):
 * activate 邀约核销与 login 错密计数/锁定须通过 FOR UPDATE 行锁串行化, 防止双激活与丢次。
 */
@Tag("data-safety")
class SupplierPortalConcurrencyTest extends SupplierTestSupport {

    private static final String PWD = "Portal123";

    @Test
    @DisplayName("双并发激活同一邀约链接: 仅一次成功, 另一次返回 SUP-0003")
    void concurrentActivateSameTokenSucceedsOnce() throws Exception {
        Map<String, Object> invited = invite("并发激活档甲");
        String token = (String) invited.get("token");

        List<String> bodies = runTogether(List.of(
                () -> postAnon("/api/portal/activate", Map.of("token", token, "password", PWD)),
                () -> postAnon("/api/portal/activate", Map.of("token", token, "password", PWD))));

        long okCount = bodies.stream().filter(b -> "OK".equals(code(b))).count();
        long invalidCount = bodies.stream().filter(b -> "SUP-0003".equals(code(b))).count();
        assertThat(okCount).as(bodies.toString()).isEqualTo(1);
        assertThat(invalidCount).as(bodies.toString()).isEqualTo(1);
    }

    @Test
    @DisplayName("并发 5 次输错密码: 不丢次并准确触发锁定, 后续登录返回 SUP-0009")
    void concurrentWrongPasswordsTriggerLockWithoutLostUpdate() throws Exception {
        String[] created = activated("并发错密档乙");
        String account = created[1];
        List<Callable<String>> attempts = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            attempts.add(() -> postAnon("/api/portal/login",
                    Map.of("account", account, "password", "WrongPwd" + System.nanoTime())));
        }

        List<String> bodies = runTogether(attempts);
        assertThat(bodies.stream().allMatch(b -> !"OK".equals(code(b))))
                .as(bodies.toString()).isTrue();

        LocalDateTime lockedUntil = jdbc.queryForObject(
                "select locked_until from sys_user where username = ?",
                LocalDateTime.class, account);
        assertThat(lockedUntil).as("并发 5 次错密后应锁定账号").isNotNull().isAfter(LocalDateTime.now());

        String afterLock = postAnon("/api/portal/login", Map.of("account", account, "password", PWD));
        assertThat(code(afterLock)).isEqualTo("SUP-0009");
    }

    private String[] activated(String name) {
        Map<String, Object> invited = invite(name);
        postAnon("/api/portal/activate",
                Map.of("token", invited.get("token"), "password", PWD));
        return new String[]{String.valueOf(invited.get("id")), (String) invited.get("account")};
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
