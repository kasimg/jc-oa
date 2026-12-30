package com.jc.oa;

import java.util.List;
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
 * 首次结算写入与换客户并发 (ticket 03): 项目行锁串行化结算写入与换客户, 结果按实际生效先后解释,
 * 客户结算归属快照不随换客户错位, 首次提交先落者拒换客户.
 */
@Tag("data-safety")
class ProjectSettlementLockConcurrencyTest extends ProjectSettlementLockSupport {

    @AfterEach
    void dropProbeObjects() {
        for (String trigger : List.of("psl_sleep_settle_trg", "psl_sleep_cus_trg",
                "psl_sleep_proj_trg")) {
            jdbc.execute("drop trigger if exists " + trigger + " on settle_apply");
            jdbc.execute("drop trigger if exists " + trigger + " on settle_customer");
            jdbc.execute("drop trigger if exists " + trigger + " on prj_project");
        }
        jdbc.execute("drop function if exists psl_sleep_fn()");
        jdbc.execute("drop sequence if exists psl_probe_seq");
    }

    @Test
    @DisplayName("供应商首次正式提交先进入时换客户被拒, 原结算留给原客户")
    void concurrentSupplierSubmitAndCustomerChange() throws Exception {
        String name = "PEB03-CONC-SUP-" + sfx;
        String code = createSettleProject("CONC-SUP");
        long pid = pidOf(code);
        armTrigger("settle_apply", "new.project_id = " + pid, "psl_sleep_settle_trg");
        String cookieB = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> res = race(
                () -> postAs(cookieB, "/api/settle/create", settleCreateBody(code, false)),
                () -> postAs(cookie, "/api/project/update", updateBase(code, name, altCustomer)));
        assertThat(read(res.get(0), "$.code", String.class)).as(res.get(0)).isEqualTo("OK");
        assertThat(read(res.get(1), "$.code", String.class)).as(res.get(1)).isEqualTo("PRJ-0079");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where id = ?",
                Long.class, pid)).isEqualTo(Long.valueOf(pool));
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where project_id = ?",
                Integer.class, pid)).isEqualTo(1);
        assertThat(locked(code)).isTrue();
    }

    @Test
    @DisplayName("客户结算首笔先进入时换客户被拒, 归属快照保持原客户")
    void concurrentCustomerSettleAndCustomerChange() throws Exception {
        String name = "PEB03-CONC-CUS-" + sfx;
        String code = createSettleProject("CONC-CUS");
        long pid = pidOf(code);
        armTrigger("settle_customer", "new.project_id = " + pid, "psl_sleep_cus_trg");
        String cookieB = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> res = race(
                () -> postAs(cookieB, "/api/settle/customer-save",
                        customerSaveBody(code, "2026-11", "2026-11-01", "2026-11-30", "gross", "100")),
                () -> postAs(cookie, "/api/project/update", updateBase(code, name, altCustomer)));
        assertThat(read(res.get(0), "$.code", String.class)).as(res.get(0)).isEqualTo("OK");
        assertThat(read(res.get(1), "$.code", String.class)).as(res.get(1)).isEqualTo("PRJ-0079");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where id = ?",
                Long.class, pid)).isEqualTo(Long.valueOf(pool));
        assertThat(jdbc.queryForObject("select snapshot_customer_id from settle_customer "
                + "where project_id = ?", Long.class, pid)).isEqualTo(Long.valueOf(pool));
        assertThat(locked(code)).isTrue();
    }

    @Test
    @DisplayName("换客户先提交生效后录入客户结算, 归属快照跟随新客户不错位")
    void customerChangeFirstThenCustomerSettleSnapshotsNewCustomer() throws Exception {
        String name = "PEB03-CONC-REV-" + sfx;
        String code = createSettleProject("CONC-REV");
        long pid = pidOf(code);
        armTrigger("prj_project", "old.id = " + pid, "psl_sleep_proj_trg");
        String cookieB = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> res = race(
                () -> postAs(cookieB, "/api/project/update", updateBase(code, name, altCustomer)),
                () -> postAs(cookie, "/api/settle/customer-save",
                        customerSaveBody(code, "2026-11", "2026-11-01", "2026-11-30", "gross", "120")));
        assertThat(read(res.get(0), "$.code", String.class)).as(res.get(0)).isEqualTo("OK");
        assertThat(read(res.get(1), "$.code", String.class)).as(res.get(1)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where id = ?",
                Long.class, pid)).isEqualTo(Long.valueOf(altCustomer));
        assertThat(jdbc.queryForObject("select snapshot_customer_id from settle_customer "
                + "where project_id = ?", Long.class, pid)).isEqualTo(Long.valueOf(altCustomer));
        assertThat(locked(code)).isTrue();
    }

    @Test
    @DisplayName("换客户先提交生效后首次供应商提交, 二者均可按生效顺序解释且已锁定")
    void customerChangeFirstThenSupplierSubmit() throws Exception {
        String name = "PEB03-CONC-SREV-" + sfx;
        String code = createSettleProject("CONC-SREV");
        long pid = pidOf(code);
        armTrigger("prj_project", "old.id = " + pid, "psl_sleep_proj_trg");
        String cookieB = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> res = race(
                () -> postAs(cookieB, "/api/project/update", updateBase(code, name, altCustomer)),
                () -> postAs(cookie, "/api/settle/create", settleCreateBody(code, false)));
        assertThat(read(res.get(0), "$.code", String.class)).as(res.get(0)).isEqualTo("OK");
        assertThat(read(res.get(1), "$.code", String.class)).as(res.get(1)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where id = ?",
                Long.class, pid)).isEqualTo(Long.valueOf(altCustomer));
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where project_id = ?",
                Integer.class, pid)).isEqualTo(1);
        assertThat(locked(code)).isTrue();
    }

    private void armTrigger(String table, String when, String triggerName) {
        jdbc.execute("drop trigger if exists " + triggerName + " on " + table);
        jdbc.execute("drop function if exists psl_sleep_fn()");
        jdbc.execute("drop sequence if exists psl_probe_seq");
        jdbc.execute("create sequence psl_probe_seq");
        jdbc.execute("""
            create function psl_sleep_fn() returns trigger language plpgsql as $$
            begin
                perform nextval('psl_probe_seq');
                perform pg_sleep(0.8);
                return new;
            end $$""");
        String timing = "prj_project".equals(table) ? "before update" : "before insert";
        jdbc.execute("create trigger " + triggerName + " " + timing + " on " + table
                + " for each row when (" + when + ") execute function psl_sleep_fn()");
    }

    private List<String> race(Callable<String> first, Callable<String> second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> one = pool.submit(first);
            awaitProbe();
            Future<String> two = pool.submit(second);
            return List.of(one.get(), two.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private void awaitProbe() throws Exception {
        for (int i = 0; i < 200; i++) {
            Boolean called = jdbc.queryForObject("select is_called from psl_probe_seq", Boolean.class);
            if (Boolean.TRUE.equals(called)) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("写入未进入触发器");
    }
}
