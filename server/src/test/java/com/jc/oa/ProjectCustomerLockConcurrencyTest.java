package com.jc.oa;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 首次生产记录与换客户并发 (ticket 02): 项目主档行锁让两者串行 — 先发生生产事实时,
 * 换客户必须被拒, 原客户的生产记录不允许随项目转到新客户.
 */
@Tag("data-safety")
class ProjectCustomerLockConcurrencyTest extends ProjectCustomerLockSupport {

    @AfterEach
    void dropProbeObjects() {
        jdbc.execute("drop trigger if exists pcl_sleep_daily_trg on daily_report");
        jdbc.execute("drop trigger if exists pcl_sleep_base_trg on base_task_daily");
        jdbc.execute("drop function if exists pcl_sleep_fn()");
        jdbc.execute("drop sequence if exists pcl_probe_seq");
    }

    @Test
    @DisplayName("项目日报首填与换客户并发: 日报先进入写入时换客户被拒, 记录不转移")
    void concurrentCustomerChangeAndFirstDailyReportCannotTransferRecord() throws Exception {
        String name = "并发日报项目" + sfx;
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        String code = read(created, "$.data.id", String.class);
        long pid = pidOf(code);
        armTrigger("daily_report", "new.project_id = " + pid, "pcl_sleep_daily_trg");
        String cookieB = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> res = race(
                () -> postAs(cookieB, "/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                        "quality", 98, "items", List.of())),
                () -> postAs(cookie, "/api/project/update", updateBase(code, name, altCustomer)));
        String dailyResp = res.get(0);
        String changeResp = res.get(1);
        assertThat(read(dailyResp, "$.code", String.class)).as(dailyResp).isEqualTo("OK");
        assertThat(read(changeResp, "$.code", String.class)).as(changeResp).isEqualTo("PRJ-0079");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where id = ?", Long.class, pid))
                .isEqualTo(Long.valueOf(pool));
        assertThat(jdbc.queryForObject("select count(*) from daily_report where project_id = ?", Integer.class, pid))
                .isEqualTo(1);
        assertThat(locked(code)).isTrue();
    }

    @Test
    @DisplayName("基地任务日报首次正数与换客户并发: 正数先进入写入时换客户被拒, 记录归属原客户")
    void concurrentCustomerChangeAndFirstBaseTaskDailyCannotTransferRecord() throws Exception {
        String name = "并发基地项目" + sfx;
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        String code = read(created, "$.data.id", String.class);
        long pid = pidOf(code);
        long taskId = createBaseTask(code, "语音转写", "条", stage);
        long empId = 770002L;
        jdbc.update("insert into base_task_member (task_id, emp_id, emp_name, join_date) "
                + "values (?, ?, '并发成员', current_date)", taskId, empId);
        armTrigger("base_task_daily", "new.task_id = " + taskId, "pcl_sleep_base_trg");
        String cookieB = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> res = race(
                () -> postAs(cookieB, "/api/base/task/daily", Map.of("taskId", taskId, "empId", empId,
                        "reportDate", "2026-01-01", "qty", 5)),
                () -> postAs(cookie, "/api/project/update", updateBase(code, name, altCustomer)));
        String baseResp = res.get(0);
        String changeResp = res.get(1);
        assertThat(read(baseResp, "$.code", String.class)).as(baseResp).isEqualTo("OK");
        assertThat(read(changeResp, "$.code", String.class)).as(changeResp).isEqualTo("PRJ-0079");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where id = ?", Long.class, pid))
                .isEqualTo(Long.valueOf(pool));
        assertThat(jdbc.queryForObject("select qty from base_task_daily where task_id = ?", java.math.BigDecimal.class,
                taskId)).isEqualByComparingTo("5");
        assertThat(locked(code)).isTrue();
    }

    private void armTrigger(String table, String when, String triggerName) {
        jdbc.execute("drop trigger if exists " + triggerName + " on " + table);
        jdbc.execute("drop function if exists pcl_sleep_fn()");
        jdbc.execute("drop sequence if exists pcl_probe_seq");
        jdbc.execute("create sequence pcl_probe_seq");
        jdbc.execute("""
            create function pcl_sleep_fn() returns trigger language plpgsql as $$
            begin
                perform nextval('pcl_probe_seq');
                perform pg_sleep(0.8);
                return new;
            end $$""");
        jdbc.execute("create trigger " + triggerName + " before insert on " + table
                + " for each row when (" + when + ") execute function pcl_sleep_fn()");
    }

    /** 先让生产写入进入事务 (触发器已取非事务序列号 = 已持有项目行锁) 再发换客户 */
    private List<String> race(Callable<String> production, Callable<String> change) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> first = pool.submit(production);
            awaitProbe();
            Future<String> second = pool.submit(change);
            return List.of(first.get(), second.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private void awaitProbe() throws Exception {
        for (int i = 0; i < 200; i++) {
            Boolean called = jdbc.queryForObject("select is_called from pcl_probe_seq", Boolean.class);
            if (Boolean.TRUE.equals(called)) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("生产写入未进入触发器");
    }
}
