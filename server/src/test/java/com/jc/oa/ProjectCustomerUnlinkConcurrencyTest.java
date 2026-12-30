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
 * 首次锁定事实与换客户解除关联并发 (ticket 06): 项目主档行锁让两者串行,
 * 日报先进入写入时换客户被拒, 原客户合同/询报价关联与项目原状全部保留且无成功日志.
 */
@Tag("data-safety")
class ProjectCustomerUnlinkConcurrencyTest extends ProjectCustomerUnlinkSupport {

    @AfterEach
    void dropProbeObjects() {
        jdbc.execute("drop trigger if exists peb06_sleep_daily_trg on daily_report");
        jdbc.execute("drop function if exists peb06_sleep_fn()");
        jdbc.execute("drop sequence if exists peb06_probe_seq");
    }

    @Test
    @DisplayName("项目日报首填与换客户并发: 日报先进入写入时换客户被拒, 旧关联与原客户不变")
    void concurrentFirstDailyReportAndCustomerChangeKeepsLinks() throws Exception {
        long customerId = Long.parseLong(pool);
        String name = "并发解关联项目" + sfx;
        long contactId = insertContact(customerId, "并发保留对接" + sfx);
        String code = createBasicProject(name);
        setContact(code, name, contactId);
        String contractNo = "HT-PEB06-RACE-" + sfx;
        saveContract(contractNo, "并发保留合同", customerId, List.of(code));
        String inquiryId = createInquiry(customerId, code);
        long pid = pidOf(code);
        int logsBefore = logCount(code);
        armTrigger(pid);
        String cookieB = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> res = race(
                () -> postAs(cookieB, "/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                        "quality", 98, "items", List.of())),
                () -> postAs(cookie, "/api/project/update", switchBody(code, name, altCustomer)));
        assertThat(read(res.get(0), "$.code", String.class)).as(res.get(0)).isEqualTo("OK");
        assertThat(read(res.get(1), "$.code", String.class)).as(res.get(1)).isEqualTo("PRJ-0079");
        Map<String, Object> row = rowOf(code);
        assertThat(row).containsEntry("customer", pool).containsEntry("name", name)
                .containsEntry("pms", List.of("沈枭雄")).containsEntry("bizOwners", List.of("林川"))
                .containsEntry("customerChangeHasLinks", true);
        assertThat(String.valueOf(row.get("customerContacts"))).contains("并发保留对接" + sfx);
        assertThat(locked(code)).isTrue();
        assertThat(logCount(code)).isEqualTo(logsBefore + 1);
        assertThat(String.valueOf(rowOf(code).get("logs"))).doesNotContain("客户：");
        assertThat((List<String>) contractRowByNo(contractNo).get("projectIds")).containsExactly(code);
        assertThat(inquiryRowById(inquiryId)).containsEntry("projectId", String.valueOf(pid))
                .containsEntry("projectCode", code).containsEntry("customerId", pool);
        assertThat(jdbc.queryForObject("select count(*) from daily_report where project_id = ?",
                Integer.class, pid)).isEqualTo(1);
    }

    private void armTrigger(long pid) {
        jdbc.execute("drop trigger if exists peb06_sleep_daily_trg on daily_report");
        jdbc.execute("drop function if exists peb06_sleep_fn()");
        jdbc.execute("drop sequence if exists peb06_probe_seq");
        jdbc.execute("create sequence peb06_probe_seq");
        jdbc.execute("""
            create function peb06_sleep_fn() returns trigger language plpgsql as $$
            begin
                perform nextval('peb06_probe_seq');
                perform pg_sleep(0.8);
                return new;
            end $$""");
        jdbc.execute("create trigger peb06_sleep_daily_trg before insert on daily_report "
                + "for each row when (new.project_id = " + pid + ") execute function peb06_sleep_fn()");
    }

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
            Boolean called = jdbc.queryForObject("select is_called from peb06_probe_seq", Boolean.class);
            if (Boolean.TRUE.equals(called)) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("生产写入未进入触发器");
    }
}
