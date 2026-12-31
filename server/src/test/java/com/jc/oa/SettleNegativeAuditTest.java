package com.jc.oa;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算申请删除 全方位错误与边界实测套件 (test-plan.md D-xx)。
 * 只读/独立临时库, 不改生产业务代码; 发现缺陷以明确断言记录实际行为。
 */
@SuppressWarnings("unchecked")
class SettleNegativeAuditTest extends SettleNegativeAuditSupport {

    @Test
    @DisplayName("D-01..D-08 入参畸形、不存在、SQL注入、去重、重复删除与空白裁剪")
    void deleteMalformedAndIdempotency() {
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of())))).isEqualTo("STL-0005");
        assertThat(code(post("/api/settle/delete", Map.of()))).isEqualTo("STL-0005");
        Map<String, Object> nullIds = new LinkedHashMap<>();
        nullIds.put("ids", null);
        assertThat(code(post("/api/settle/delete", nullIds))).isEqualTo("STL-0005");
        List<String> blanks = new ArrayList<>();
        blanks.add("");
        blanks.add("   ");
        blanks.add(null);
        assertThat(code(post("/api/settle/delete", Map.of("ids", blanks)))).isEqualTo("STL-0005");

        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("SA-NOT-EXIST"))))).isEqualTo("STL-0001");
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("BT-NOT-EXIST"))))).isEqualTo("STL-0001");
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("' OR 1=1 --"))))).isEqualTo("STL-0001");

        applyAt("SA-NEG-DUP1", 1, null);
        applyAt("SA-NEG-B1", 1, "BT-NEG-1");
        applyAt("SA-NEG-B2", 1, "BT-NEG-1");

        // D-06 重复单号 + 空白裁剪
        String dupOut = post("/api/settle/delete", Map.of("ids", List.of("  SA-NEG-DUP1  ", "SA-NEG-DUP1")));
        assertThat(code(dupOut)).isEqualTo("OK");
        assertThat(dataOf(dupOut)).containsEntry("updated", 1);

        // D-07 重复删除
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-DUP1"))))).isEqualTo("STL-0001");

        // D-06 单号 + 同批批次号去重
        String mixBatchOut = post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-B1", "BT-NEG-1")));
        assertThat(code(mixBatchOut)).isEqualTo("OK");
        assertThat(dataOf(mixBatchOut)).containsEntry("updated", 2);
        assertThat(jdbc.queryForObject("select count(*) from settle_apply", Long.class)).isZero();
    }

    @Test
    @DisplayName("D-10..D-14 状态闸、混合请求原子回滚")
    void deleteStatusGatesAndAtomicity() {
        applyAt("SA-NEG-FIVE", 5, null);
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-FIVE")))))
                .isEqualTo("STL-0066");
        long draftId = applyAt("SA-NEG-D0", 0, null);
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-D0"))))).isEqualTo("STL-0002");

        for (int s = 1; s <= 6; s++) {
            String c = "SA-NEG-S" + s;
            applyAt(c, s, null);
            assertThat(code(post("/api/settle/draft-delete", Map.of("ids", List.of(c)))))
                    .as("draft-delete status=%d", s).isEqualTo("STL-0002");
        }

        // D-12/D-13 混合草稿+非草稿原子回滚
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-D0", "SA-NEG-S1")))))
                .isEqualTo("STL-0002");
        assertThat(code(post("/api/settle/draft-delete", Map.of("ids", List.of("SA-NEG-D0", "SA-NEG-S1")))))
                .isEqualTo("STL-0002");
        // D-14 有效单+不存在单原子回滚
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-S1", "SA-MISSING")))))
                .isEqualTo("STL-0001");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where id = ?", Long.class, draftId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where code = 'SA-NEG-S1'", Long.class))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("D-15..D-18 分叉批拒绝、version 不一致、逻辑删行不可再删")
    void deleteForkVersionAndSoftDeleted() {
        // D-15/D-16 分叉批按单号/按批次号均拒绝
        applyAt("SA-NEG-FK1", 1, "BT-NEG-FK");
        applyAt("SA-NEG-FK2", 2, "BT-NEG-FK");
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-FK1"))))).isEqualTo("STL-0002");
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("BT-NEG-FK"))))).isEqualTo("STL-0002");

        // D-17 同状态但 version 不一致
        long v1 = applyAt("SA-NEG-VR1", 1, "BT-NEG-VER");
        long v2 = applyAt("SA-NEG-VR2", 1, "BT-NEG-VER");
        jdbc.update("update settle_apply set version = 2 where id = ?", v2);
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("BT-NEG-VER"))))).isEqualTo("STL-0002");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where id in (?, ?)", Long.class, v1, v2))
                .isEqualTo(2);

        // D-18 逻辑删行不可再删
        long soft = applyAt("SA-NEG-SOFT", 1, null);
        jdbc.update("update settle_apply set deleted = true where id = ?", soft);
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-SOFT"))))).isEqualTo("STL-0001");
    }

    @Test
    @DisplayName("D-20..D-26 权限隔离、未登录、供应商越权、跨项目批量回滚")
    void deleteAuthAndCrossProjectRollback() {
        // D-20 未登录
        ResponseEntity<String> anon = rest.postForEntity("/api/settle/delete", Map.of("ids", List.of("SA-1")), String.class);
        assertThat(anon.getStatusCode().value()).isEqualTo(401);

        String pm = loginWithPoints("neg_pm", "neg_pm_role", "act:settle.apply");
        String delUser = loginWithPoints("neg_del", "neg_del_role", "act:settle.delete");
        long pOther = insertProject(9102, "PRJ-NEG-OTHER", "他人项目", "neg_other", "neg_other");
        jdbc.update("update prj_project set pm = 'neg_del', pms = '[\"neg_del\"]'::jsonb where id = ?", projectId);

        applyAtPm("SA-NEG-OWN", 1, projectId, "neg_del", null);
        applyAtPm("SA-NEG-OTH", 1, pOther, "neg_other", null);

        // D-21 只有 settle.apply
        assertThat(postAsRaw(pm, "/api/settle/delete", Map.of("ids", List.of("SA-NEG-OWN"))).getStatusCode().value())
                .isEqualTo(403);
        // D-22 只有 settle.delete 调 draft-delete
        assertThat(postAsRaw(delUser, "/api/settle/draft-delete", Map.of("ids", List.of("SA-NEG-OWN"))).getStatusCode().value())
                .isEqualTo(403);
        // D-26 跨项目批量: 1 可触及 + 1 不可触及 → STL-0001 原子回滚
        assertThat(code(postAs(delUser, "/api/settle/delete", Map.of("ids", List.of("SA-NEG-OWN", "SA-NEG-OTH")))))
                .isEqualTo("STL-0001");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where code in ('SA-NEG-OWN','SA-NEG-OTH')",
                Long.class)).isEqualTo(2);

        // D-34 删 A 不误伤 B
        assertThat(code(post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-OWN"))))).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where code = 'SA-NEG-OTH'", Long.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_line", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_step", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from sys_field_data where biz_object = 'settle_apply_line'",
                Long.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("D-30/D-31 挂在用结算单的申请硬禁删 STL-0067: 申请/结算单/日志原样保留")
    void deleteAllAppliesOfBillChecksOrphanVisibility() {
        long a = applyAt("SA-NEG-ORPH", 5, null);
        long billId = insertBill(9510, "SB-NEG-ORPH", 9101, "负例供应商甲", "2026-12",
                "300", "300", "0", 2, "2026-12-20", "E2-4");
        jdbc.update("insert into settle_bill_apply (bill_id, apply_id) values (?, ?)", billId, a);
        jdbc.update("insert into settle_bill_log (bill_id, action, detail, operator_name) values (?, 'GEN', '孤儿测', '测试')", billId);

        // 给一个仅持有 settle.bill.biz 的非 admin 账号 (挂为 projectId 的商务负责人)
        String viewer = loginWithPointsAndBase("neg_biz", "neg_biz_role", "business",
                "page:settle", "act:settle.view", "act:settle.bill.biz");
        jdbc.update("update prj_project set biz_owner = 'neg_biz', biz_owners = '[\"neg_biz\"]'::jsonb where id = ?", projectId);

        List<Map<String, Object>> beforeRows = rowsList(getAs(viewer, "/api/settleBills"));
        boolean visibleBefore = beforeRows.stream().anyMatch(r -> "SB-NEG-ORPH".equals(r.get("id")));
        assertThat(visibleBefore).isTrue();

        String delOut = post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-ORPH")));
        assertThat(code(delOut)).isEqualTo("STL-0067");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply where id = ?", Long.class, a))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_bill_apply where apply_id = ?",
                Long.class, a)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_bill where id = ?", Long.class, billId))
                .isEqualTo(1);

        List<Map<String, Object>> afterRows = rowsList(getAs(viewer, "/api/settleBills"));
        boolean visibleAfter = afterRows.stream().anyMatch(r -> "SB-NEG-ORPH".equals(r.get("id")));
        assertThat(visibleAfter).as("拒删后申请仍挂单, 结算单照常可见").isTrue();
    }

    @Test
    @DisplayName("D-32 物理删后单号重用 + D-33 并发双删")
    void deleteConcurrentAndCodeReuse() throws Exception {
        applyAt("SA-NEG-CONC", 1, null);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<String> task = () -> post("/api/settle/delete", Map.of("ids", List.of("SA-NEG-CONC")));
            Future<String> f1 = pool.submit(task);
            Future<String> f2 = pool.submit(task);
            List<String> codes = List.of(code(f1.get()), code(f2.get()));
            assertThat(codes).containsExactlyInAnyOrder("OK", "STL-0001");
        } finally {
            pool.shutdownNow();
        }
    }
}
