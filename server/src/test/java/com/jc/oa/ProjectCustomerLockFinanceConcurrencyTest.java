package com.jc.oa;

import java.util.LinkedHashMap;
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
 * 首次财务事实与换客户并发 (ticket 04): 财务写入先锁项目行落事实, 换客户经同一行锁串行;
 * 财务事实先进入时换客户被拒, 原单据不随项目转到新客户.
 */
@Tag("data-safety")
class ProjectCustomerLockFinanceConcurrencyTest extends ProjectCustomerLockFinanceSupport {

    @AfterEach
    void dropProbeObjects() {
        for (String table : List.of("fin_expense", "fin_invoice", "fin_receivable")) {
            jdbc.execute("drop trigger if exists pclf_sleep_trg on " + table);
        }
        jdbc.execute("drop function if exists pclf_sleep_fn()");
        jdbc.execute("drop sequence if exists pclf_probe_seq");
    }

    @Test
    @DisplayName("项目专项费用写入与换客户并发: 费用先进入时换客户被拒")
    void concurrentProjectExpenseBlocksCustomerChange() throws Exception {
        String name = "并发费用项目" + sfx;
        String code = createSimpleProject(name);
        long pid = pidOf(code);
        armTrigger("fin_expense", "new.project_id = " + pid);
        String cookieB = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        List<String> res = race(
                () -> postAs(cookieB, "/api/expense/save", Map.of("kind", "project", "project", code,
                        "attributionMonth", "2026-12", "occurredOn", "2026-12-10", "amount", "100")),
                () -> postAs(cookie, "/api/project/update", updateBase(code, name, altCustomer)));
        assertThat(read(res.get(0), "$.code", String.class)).as(res.get(0)).isEqualTo("OK");
        assertThat(read(res.get(1), "$.code", String.class)).as(res.get(1)).isEqualTo("PRJ-0079");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where id = ?", Long.class, pid))
                .isEqualTo(Long.valueOf(pool));
        assertThat(jdbc.queryForObject("select project_id from fin_expense where project_id = ?",
                Long.class, pid)).as("费用归属仍为原项目").isEqualTo(pid);
        assertThat(locked(code)).isTrue();
    }

    @Test
    @DisplayName("开票与换客户并发: 发票/应收先进入时换客户被拒且单据归属不变")
    void concurrentInvoiceLaunchBlocksCustomerChange() throws Exception {
        String name = "并发开票项目" + sfx;
        String code = createSimpleProject(name);
        long pid = pidOf(code);
        armTrigger("fin_invoice", "new.project_id = " + pid);
        String cookieB = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        String invoiceNo = "INV-CONC-" + sfx;
        List<String> res = race(
                () -> postAs(cookieB, "/api/ar/invoice-launch", launchBody(code, invoiceNo)),
                () -> postAs(cookie, "/api/project/update", updateBase(code, name, altCustomer)));
        assertThat(read(res.get(0), "$.code", String.class)).as(res.get(0)).isEqualTo("OK");
        assertThat(read(res.get(1), "$.code", String.class)).as(res.get(1)).isEqualTo("PRJ-0079");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where id = ?", Long.class, pid))
                .isEqualTo(Long.valueOf(pool));
        assertThat(jdbc.queryForObject("select project_id from fin_invoice where invoice_no = ?",
                Long.class, invoiceNo)).isEqualTo(pid);
        assertThat(jdbc.queryForObject("select project_id from fin_receivable where invoice_no = ?",
                Long.class, invoiceNo)).isEqualTo(pid);
        assertThat(locked(code)).isTrue();
    }

    @Test
    @DisplayName("手动应收与换客户并发: 应收先进入时换客户被拒且单据归属不变")
    void concurrentManualReceivableBlocksCustomerChange() throws Exception {
        String name = "并发应收项目" + sfx;
        String code = createSimpleProject(name);
        long pid = pidOf(code);
        armTrigger("fin_receivable", "new.project_id = " + pid);
        String cookieB = loginSession(SMOKE_USER, SMOKE_PASSWORD);
        Map<String, Object> arBody = new LinkedHashMap<>();
        arBody.put("customer", pool);
        arBody.put("proj", code);
        arBody.put("amount", "88");
        arBody.put("remark", "并发应收");
        List<String> res = race(
                () -> postAs(cookieB, "/api/ar/manual-entry", arBody),
                () -> postAs(cookie, "/api/project/update", updateBase(code, name, altCustomer)));
        assertThat(read(res.get(0), "$.code", String.class)).as(res.get(0)).isEqualTo("OK");
        assertThat(read(res.get(1), "$.code", String.class)).as(res.get(1)).isEqualTo("PRJ-0079");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where id = ?", Long.class, pid))
                .isEqualTo(Long.valueOf(pool));
        assertThat(jdbc.queryForObject("select customer_id from fin_receivable where project_id = ?",
                Long.class, pid)).isEqualTo(Long.valueOf(pool));
        assertThat(locked(code)).isTrue();
    }

    private Map<String, Object> launchBody(String projectCode, String invoiceNo) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", pool);
        body.put("proj", projectCode);
        body.put("invoiceNo", invoiceNo);
        body.put("issuedOn", "2026-12-01");
        body.put("type", "专票");
        body.put("tax", "6%");
        body.put("deduct", "全额抵扣");
        body.put("amount", "106.00");
        return body;
    }

    private void armTrigger(String table, String when) {
        jdbc.execute("drop trigger if exists pclf_sleep_trg on " + table);
        jdbc.execute("drop function if exists pclf_sleep_fn()");
        jdbc.execute("drop sequence if exists pclf_probe_seq");
        jdbc.execute("create sequence pclf_probe_seq");
        jdbc.execute("""
            create function pclf_sleep_fn() returns trigger language plpgsql as $$
            begin
                perform nextval('pclf_probe_seq');
                perform pg_sleep(0.8);
                return new;
            end $$""");
        jdbc.execute("create trigger pclf_sleep_trg before insert on " + table
                + " for each row when (" + when + ") execute function pclf_sleep_fn()");
    }

    /** 先让财务写入进入事务 (触发器已取非事务序列号 = 已持有项目行锁) 再发换客户 */
    private List<String> race(Callable<String> finance, Callable<String> change) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> first = pool.submit(finance);
            awaitProbe();
            Future<String> second = pool.submit(change);
            return List.of(first.get(), second.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private void awaitProbe() throws Exception {
        for (int i = 0; i < 200; i++) {
            Boolean called = jdbc.queryForObject("select is_called from pclf_probe_seq", Boolean.class);
            if (Boolean.TRUE.equals(called)) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("财务写入未进入触发器");
    }
}
