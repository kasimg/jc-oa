package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目发号回归:
 * ① 软删行占号 (uk_prj_project_code 全表唯一含软删) 时新项目跳过旧号, 不再折 PRJ-0021;
 * ② 同日并发创建 (独立会话) 均成功且编号不同; 同客户同名并发只留一份且失败方得同名提示;
 * ③ 改基础信息/开始日期不重新发号。
 */
class ProjectWriteDupKeyTest extends ProjectPersonnelFixture {

    private String pool;

    @BeforeEach
    void seedBizPool() {
        pool = String.valueOf(personnelCustomerPool("林川"));
    }

    @AfterEach
    void resetClock() {
        OaTime.pinForTest(null);
    }

    @Test
    void softDeletedCodeOccupantIsSkipped() {
        OaTime.pinForTest(LocalDateTime.of(2032, 3, 2, 10, 0));
        jdbc.update("insert into prj_project (code, name, start_on, deleted, customer_id, pm, pms, biz_owners, biz_owner)"
                + " values (?, ?, current_date, true, 999999999, '管理员', '[\"管理员\"]'::jsonb, '[\"管理员\"]'::jsonb, '管理员')",
                "project-20320302-1", "FX4删号占位");
        String json = create("FX4删号创建");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.id", String.class)).isEqualTo("project-20320302-2");
    }

    @Test
    void updateBaseInfoAndStartDateDoesNotRenumber() {
        OaTime.pinForTest(LocalDateTime.of(2032, 3, 5, 10, 0));
        String created = create("发号不重编项目");
        String code = read(created, "$.data.id", String.class);
        assertThat(code).isEqualTo("project-20320305-1");
        String updated = post("/api/project/update", Map.of("id", code, "name", "发号不重编项目改",
                "customer", pool, "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"),
                "started", "2026-10-01", "deadline", "2026-12-31", "accuracy", 95, "insiders", 3));
        assertThat(read(updated, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(updated, "$.data.id", String.class)).isEqualTo(code);
        assertThat(jdbc.queryForObject("select code from prj_project where name = ? and deleted = false",
                String.class, "发号不重编项目改")).isEqualTo(code);
    }

    @Test
    void concurrentCreateDifferentNamesBothSucceedWithDistinctCodes() throws Exception {
        OaTime.pinForTest(LocalDateTime.of(2032, 3, 3, 10, 0));
        String session2 = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        Map<String, Object> body1 = createBody("并发不同名甲");
        Map<String, Object> body2 = createBody("并发不同名乙");
        List<String> results = runTogether(
                () -> postAs(cookie, "/api/project/create", body1),
                () -> postAs(session2, "/api/project/create", body2));
        assertThat(results.stream().map(j -> read(j, "$.code", String.class)).toList())
                .containsExactly("OK", "OK");
        List<String> codes = results.stream().map(j -> read(j, "$.data.id", String.class)).toList();
        assertThat(codes).containsExactlyInAnyOrder("project-20320303-1", "project-20320303-2");
        assertThat(jdbc.queryForObject("select count(distinct code) from prj_project where code in (?, ?)",
                Integer.class, codes.get(0), codes.get(1))).isEqualTo(2);
    }

    @Test
    void concurrentCreateSameNameKeepsOneAndRejectsOtherAsNameConflict() throws Exception {
        OaTime.pinForTest(LocalDateTime.of(2032, 3, 4, 10, 0));
        String session2 = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        Map<String, Object> body = createBody("并发同名项目");
        List<String> results = runTogether(
                () -> postAs(cookie, "/api/project/create", body),
                () -> postAs(session2, "/api/project/create", body));
        List<String> envelopeCodes = results.stream()
                .map(j -> read(j, "$.code", String.class)).toList();
        assertThat(envelopeCodes).contains("OK").doesNotContain("PRJ-0021");
        assertThat(envelopeCodes.stream().filter(c -> !"OK".equals(c)).toList())
                .hasSize(1).allMatch(c -> "PRJ-0022".equals(c) || "PRJ-0037".equals(c));
        String failed = results.stream()
                .filter(j -> !"OK".equals(read(j, "$.code", String.class))).findFirst().orElseThrow();
        assertThat(read(failed, "$.message", String.class)).contains("同名");
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name = ? and deleted = false",
                Integer.class, "并发同名项目")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select code from prj_project where name = ? and deleted = false",
                String.class, "并发同名项目")).isEqualTo("project-20320304-1");
    }

    private String create(String name) {
        return post("/api/project/create", createBody(name));
    }

    private Map<String, Object> createBody(String name) {
        return Map.of("name", name, "customer", pool,
                "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"), "started", "2026-09-01");
    }

    private String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @SafeVarargs
    private static List<String> runTogether(Callable<String>... tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.length);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (Callable<String> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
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
