package com.jc.oa;

import java.sql.Connection;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目结算周期首次并发保存验收 (审计 ticket 03): 两笔首存并发撞项目唯一索引时,
 * 冲突方返回明确业务冲突码而非未捕获数据库异常 (HTTP 500)。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class SettleProjectCycleConcurrencyTest extends SettleCustomerPeriodTestSupport {

    private static final String CODE = "PRJ-CYCLE-CONC";
    private static final String NAME = "周期并发项目";

    @Test
    void concurrentFirstCycleSaveReturnsBusinessConflictInsteadOf500() throws Exception {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("insert into settle_project_cycle (project_id, cycle_type) "
                        + "values (9102, 'monthly')");
            }
            Future<ResponseEntity<String>> future = pool.submit(() -> rest.exchange(CYCLE_URL,
                    HttpMethod.POST, new HttpEntity<>(Map.of("project", CODE, "type", "custom",
                            "startDay", 21, "endDay", 20), cookieHeader(biz)), String.class));
            waitForCycleInsertBlocked();
            conn.commit();
            ResponseEntity<String> resp = future.get(20, TimeUnit.SECONDS);
            assertThat(resp.getStatusCode().value()).isEqualTo(200);
            assertThat(code(resp.getBody())).isEqualTo("STL-0075");
            assertThat(message(resp.getBody())).contains("项目结算周期");
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("select count(*) from settle_project_cycle "
                + "where project_id = 9102 and deleted = false", Integer.class)).isEqualTo(1);
        assertThat((Map<String, Object>) monthView(biz, CODE, "2026-12").get("customerCycle"))
                .containsEntry("type", "monthly");
    }

    private void waitForCycleInsertBlocked() throws Exception {
        long deadline = System.currentTimeMillis() + 15000;
        while (System.currentTimeMillis() < deadline) {
            Integer blocked = jdbc.queryForObject("select count(*) from pg_stat_activity "
                    + "where datname = current_database() and state = 'active' "
                    + "and wait_event_type = 'Lock' "
                    + "and query ilike '%insert into settle_project_cycle%'", Integer.class);
            if (blocked != null && blocked > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("等待周期首存撞唯一索引超时");
    }
}
