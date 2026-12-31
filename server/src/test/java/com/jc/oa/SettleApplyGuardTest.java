package com.jc.oa;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
 * 票 03 防线集成测试: 驳回项目范围/节点角色闸; 已结算后驳回 vs 门户成单并发互斥;
 * 并发批量发起批次号原子唯一; 并发成单不裸 500。
 */
@Tag("data-safety")
class SettleApplyGuardTest extends SettleChainSupport {

    private static final String SUP_ACCT = "4402****9101";

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "防线供应商甲", "张三", SUP_ACCT);
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "防线供应商乙", "李四", "4402****9102");
        insertProject(9101, "PRJ-GD", "防线项目");
        insertProject(9102, "PRJ-GD2", "防线项目乙");
    }

    @Test
    @DisplayName("驳回项目范围与商务节点: 越项目 STL-0001; 待商务需商务点或项目负责人")
    void rejectChecksProjectScopeAndBizNode() {
        insertApply(9301, "SA-2612-G01", 9101, "防线供应商甲", 9101, "2026-12", 1, 1,
                "镇江嘉创", 3, "100");
        String noBiz = mineRole("gd_biz_rej", "pm", "[\"act:settle.reject\",\"act:project.tab.pm\",\"act:project.tab.biz\"]");
        String outsider = mineRole("gd_out", "pm", "[\"act:settle.reject\",\"act:settle.bizApprove\",\"act:project.tab.pm\"]");
        jdbc.update("update prj_project set pm = '别人', pms = '[\"别人\"]'::jsonb, "
                + "members = '[\"别人\"]'::jsonb where id = 9101");
        assertThat(reject(outsider, "SA-2612-G01", "越项目")).isEqualTo("STL-0001");

        String nick = "链测·gd_biz_rej";
        makeTouchable(9101, nick);
        assertThat(reject(noBiz, "SA-2612-G01", "缺商务点")).isEqualTo("STL-0019");
        jdbc.update("update prj_project set biz_owners = jsonb_build_array(?), biz_owner = ? where id = 9101",
                nick, nick);
        assertThat(reject(noBiz, "SA-2612-G01", "商务负责人可驳")).isEqualTo("OK");
    }

    @Test
    @DisplayName("内部账号不可驳待供应商确认; 本人范围商务负责人可驳待商务审批")
    void rejectSupplierNodeDeniedForInternalAndBizOwnerWithMineScopeAllowed() {
        insertApply(9305, "SA-2612-G05", 9101, "防线供应商甲", 9101, "2026-12", 2, 1,
                "镇江嘉创", 3, "100");
        String internal = mineRole("gd_rej_sup", "pm", "[\"act:settle.reject\",\"act:settle.confirm\",\"act:project.tab.pm\"]");
        makeTouchable(9101, "链测·gd_rej_sup");
        assertThat(reject(internal, "SA-2612-G05", "内部代供应商驳回")).isEqualTo("STL-0019");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_step where apply_id = 9305",
                Integer.class)).isZero();
        assertThat(reject(cookie, "SA-2612-G05", "管理员可驳")).isEqualTo("OK");

        insertApply(9306, "SA-2612-G06", 9101, "防线供应商甲", 9101, "2026-12", 1, 1,
                "镇江嘉创", 3, "100");
        String owner = mineRole("gd_biz_owner", "pm", "[\"act:settle.reject\",\"act:project.tab.biz\"]");
        String nick = "链测·gd_biz_owner";
        jdbc.update("update prj_project set pm = '别人', pms = '[\"别人\"]'::jsonb, "
                + "members = '[\"别人\"]'::jsonb, biz_owners = jsonb_build_array(?), biz_owner = ? "
                + "where id = 9101", nick, nick);
        assertThat(reject(owner, "SA-2612-G06", "本人范围商务负责人驳回")).isEqualTo("OK");
    }

    @Test
    @DisplayName("驳回节点角色: 待总经办/待财务/已结算后驳回须对应审批点")
    void rejectChecksNodeRole() {
        String outsider = mineRole("gd_out", "pm", "[\"act:settle.reject\",\"act:settle.bizApprove\",\"act:project.tab.pm\"]");
        String fin = mineRole("gd_fin_rej", "pm", "[\"act:settle.reject\",\"act:settle.finApprove\",\"act:project.tab.pm\"]");
        String gm = mineRole("gd_gm_rej", "pm", "[\"act:settle.reject\",\"act:settle.approve\",\"act:project.tab.pm\"]");
        insertApply(9302, "SA-2612-G02", 9101, "防线供应商甲", 9101, "2026-12", 3, 1,
                "镇江嘉创", 3, "100");
        makeTouchable(9101, "链测·gd_fin_rej");
        assertThat(reject(fin, "SA-2612-G02", "财务不能驳总经办")).isEqualTo("STL-0019");
        makeTouchable(9101, "链测·gd_gm_rej");
        assertThat(reject(gm, "SA-2612-G02", "总经办可驳")).isEqualTo("OK");

        insertApply(9303, "SA-2612-G03", 9101, "防线供应商甲", 9101, "2026-12", 4, 1,
                "镇江嘉创", 3, "100");
        makeTouchable(9101, "链测·gd_out");
        assertThat(reject(outsider, "SA-2612-G03", "商务不能驳财务")).isEqualTo("STL-0019");
        makeTouchable(9101, "链测·gd_fin_rej");
        assertThat(reject(fin, "SA-2612-G03", "财务可驳")).isEqualTo("OK");
        insertApply(9304, "SA-2612-G04", 9101, "防线供应商甲", 9101, "2026-12", 5, 1,
                "镇江嘉创", 3, "100");
        makeTouchable(9101, "链测·gd_out");
        assertThat(reject(outsider, "SA-2612-G04", "商务不能已结算驳")).isEqualTo("STL-0019");
        makeTouchable(9101, "链测·gd_fin_rej");
        assertThat(reject(fin, "SA-2612-G04", "财务已结算驳")).isEqualTo("OK");
    }

    @Test
    @DisplayName("并发已结算后驳回 vs 门户成单: 严格互斥, 绝不生成绑定已回退申请的在用结算单")
    void concurrentSettledRejectAndPortalGenerateAreMutuallyExclusive() throws Exception {
        insertApply(9311, "SA-2612-G11", 9101, "防线供应商甲", 9101, "2026-12", 5, 1,
                "镇江嘉创", 3, "400");
        String supplier = supplierSession("gd_sup_a", "门户供应商甲", 9101);
        List<String> bodies = runTogether(2, i -> i == 0
                ? postConcurrent(cookie, "/api/settle/reject",
                        Map.of("id", "SA-2612-G11", "note", "并发驳回"))
                : postConcurrent(supplier, "/api/settle/bill-generate",
                        Map.of("sup", "S-9101", "acct", SUP_ACCT)));
        assertThat(code(bodies.get(0))).isIn("OK", "STL-0045");
        assertThat(code(bodies.get(1))).isIn("OK", "STL-0012");
        assertThat(List.of(code(bodies.get(0)), code(bodies.get(1)))).contains("OK");
        int status = jdbc.queryForObject("select status from settle_apply where id = 9311", Integer.class);
        long activeLinks = jdbc.queryForObject("""
                select count(*) from settle_bill_apply l join settle_bill b on b.id = l.bill_id
                where l.apply_id = 9311 and b.status <> 7
                """, Long.class);
        if (status == 6) {
            assertThat(activeLinks).as("已回退申请不得挂在用结算单").isZero();
        } else {
            assertThat(status).isEqualTo(5);
            assertThat(activeLinks).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("并发批量发起: 批次号由序列原子生成, 各批互不撞号/不合并")
    void concurrentBatchCreateGetsUniqueBatchCodes() throws Exception {
        insertSupItem(9101, 9101, "内容审核", "条", "");
        insertSupItem(9102, 9102, "内容审核", "条", "");
        List<String> bodies = runTogether(4, i -> {
            String proj = i % 2 == 0 ? "PRJ-GD" : "PRJ-GD2";
            String sup = i % 2 == 0 ? "S-9101" : "S-9102";
            String session = loginSession(SMOKE_USER, SMOKE_PASSWORD);
            return postConcurrent(session, "/api/settle/create-batch",
                    Map.of("items", List.of(batchItem(proj, sup))));
        });
        List<String> batches = new ArrayList<>();
        for (String body : bodies) {
            assertThat(code(body)).as(body).isEqualTo("OK");
            batches.add(String.valueOf(dataList(body).get(0).get("batch")));
        }
        assertThat(batches).doesNotHaveDuplicates();
        assertThat(jdbc.queryForObject(
                "select count(distinct batch_code) from settle_apply where deleted = false", Long.class))
                .isEqualTo(4);
    }

    @Test
    @DisplayName("并发门户成单同批申请: 仅一张成功, 另一请求业务码收口非系统 500")
    void concurrentPortalGenerateReturnsBusinessErrorNot500() throws Exception {
        insertApply(9321, "SA-2612-G21", 9101, "防线供应商甲", 9101, "2026-12", 5, 1,
                "镇江嘉创", 3, "400");
        String supplier = supplierSession("gd_sup_b", "门户供应商乙", 9101);
        List<String> bodies = runTogether(2, i -> postConcurrent(supplier, "/api/settle/bill-generate",
                Map.of("sup", "S-9101", "acct", SUP_ACCT)));
        assertThat(bodies).allSatisfy(b -> assertThat(code(b)).isNotEqualTo("SYS-500"));
        assertThat(bodies.stream().filter(b -> "OK".equals(code(b))).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_bill where supplier_id = 9101 and status <> 7", Long.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_bill_apply where apply_id = 9321", Long.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("并发补单单号唯一索引冲突: 真库并发事务撞 uk_settle_bill_code 返回 STL-0068 非 500")
    void concurrentSupplementBillCodeConflictReturnsBusinessCode() throws Exception {
        insertApply(9331, "SA-2612-G31", 9101, "防线供应商甲", 9101, "2026-12", 5, 1,
                "镇江嘉创", 3, "100");
        insertBill(9501, "SB-2612-S9101", 9101, "防线供应商甲", "2026-12", "100", "100", "0", 6, null, null);
        String supplier = supplierSession("gd_sup_c", "门户供应商丙", 9101);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try (Connection helper = dataSource.getConnection()) {
            helper.setAutoCommit(false);
            try (PreparedStatement ps = helper.prepareStatement("""
                    insert into settle_bill (id, code, supplier_id, supplier_name, payer_id, payer_name,
                        pay_month, periods, amount, status, stamp_count, invoice_count, generated_by_name,
                        account_id, bank_snapshot, account_snapshot, amount_mid, amount_end, paid_amount,
                        is_supplement, created_by, created_at, updated_at)
                    OVERRIDING SYSTEM VALUE
                    values (9502, 'SB-2612-S9101-B', 9101, '防线供应商甲', 1, '镇江嘉创',
                        '2026-12', '["2026-12"]'::jsonb, 0, 7, 0, 0, '并发补单', 1,
                        '工商银行桩分行', '4402****9101', 0, 0, 0, true, ?, now(), now())
                    """)) {
                ps.setLong(1, smokeUserId);
                ps.executeUpdate();
            }
            Future<String> req = pool.submit(() -> postConcurrent(supplier,
                    "/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", SUP_ACCT)));
            awaitBillCodeLockWaiters();
            helper.commit();
            String body = req.get();
            assertThat(code(body)).isEqualTo("STL-0068");
            assertThat(jdbc.queryForObject(
                    "select count(*) from settle_bill where code = 'SB-2612-S9101-B'", Integer.class))
                    .isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private void awaitBillCodeLockWaiters() throws Exception {
        for (int i = 0; i < 200; i++) {
            Integer waiting = jdbc.queryForObject("select count(*) from pg_stat_activity "
                    + "where state = 'active' and wait_event_type = 'Lock'", Integer.class);
            if (waiting != null && waiting >= 1) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("并发补单请求未进入唯一索引锁等待");
    }

    private static Map<String, Object> batchItem(String proj, String sup) {
        return Map.of("proj", proj, "sup", sup, "month", "2026-11", "payMonth", "2026-12",
                "payer", "镇江嘉创", "way", "月中月末各半", "note", "", "asDraft", true,
                "lines", List.of(Map.of("type", "内容审核", "unit", "条", "qty", 10,
                        "price", 100, "amount", "", "bonus", 0, "note", "")));
    }

    private String mineRole(String username, String base, String pointsJson) {
        String session = roleSession(username, base, pointsJson);
        jdbc.update("update sys_role set data_scope = 5 where role_key = ?", "chain_" + username);
        return session;
    }

    private String reject(String cookie, String id, String note) {
        return code(postAs(cookie, "/api/settle/reject", Map.of("id", id, "note", note)));
    }

    private void makeTouchable(long projectId, String nickname) {
        jdbc.update("update prj_project set pm = ?, pms = jsonb_build_array(?) where id = ?",
                nickname, nickname, projectId);
    }

    private String postConcurrent(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).as(path).isEqualTo(200);
        return resp.getBody();
    }

    @FunctionalInterface
    private interface IndexedTask {
        String run(int index) throws Exception;
    }

    private List<String> runTogether(int threads, IndexedTask task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.run(index);
                }));
            }
            start.countDown();
            List<String> out = new ArrayList<>();
            for (Future<String> f : futures) {
                out.add(f.get());
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }
}
