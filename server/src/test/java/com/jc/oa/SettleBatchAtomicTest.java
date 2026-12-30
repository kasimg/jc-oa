package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 整批原子流转 S1–S7 (计划档 §3.1): 通过/确认/幂等/推进/驳回。 */
@Tag("data-safety")
public class SettleBatchAtomicTest extends SettleBatchAtomicBase {

    @Test
    @DisplayName("S1 商务通过整批到 2, 各留一条商务审批·通过, 两家供应商各收一条 supplier_confirm")
    void s1BusinessPassAdvancesWholeBatch() {
        String[] c = createBatchBoth(false);
        assertThat(code(postAs(bizUser, "/api/settle/pass", Map.of("id", c[0])))).isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(2);
        assertThat(applyStatus(c[1])).isEqualTo(2);
        assertThat(stepCount(c[0], "商务审批", 2, 1)).isEqualTo(1);
        assertThat(stepCount(c[1], "商务审批", 2, 1)).isEqualTo(1);
        assertThat(lastStepWho(c[0], "商务审批")).isEqualTo(BUSINESS_NAME);
        assertThat(lastStepWho(c[1], "商务审批")).isEqualTo(BUSINESS_NAME);
        assertThat(messageCount(TPL_SUP_CONFIRM, supAUser, c[0])).isEqualTo(1);
        assertThat(messageCount(TPL_SUP_CONFIRM, supBUser, c[1])).isEqualTo(1);
    }

    @Test
    @DisplayName("S2 门户 A 确认只记 A 行: 留痕/标记置位, 两行仍 2, 总经办无通知")
    void s2SupplierConfirmOnlyMarksOwnRow() {
        String[] c = readyToConfirm();
        String out = postAs(supA, "/api/settle/pass", Map.of("id", c[0], "who", SUP_A_CONTACT));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(stepCount(c[0], "供应商确认", 2, 1)).isEqualTo(1);
        assertThat(stepCount(c[1], "供应商确认", 2, 1)).isZero();
        assertThat(lastStepWho(c[0], "供应商确认")).isEqualTo(SUP_A_CONTACT);
        assertThat(applyRowFromApi(c[0])).containsEntry("supplierConfirmed", true);
        assertThat(applyRowFromApi(c[1])).containsEntry("supplierConfirmed", false);
        assertThat(applyStatus(c[0])).isEqualTo(2);
        assertThat(applyStatus(c[1])).isEqualTo(2);
        assertThat(messageCount(TPL_GM, gmUserId, c[0])).isZero();
    }

    @Test
    @DisplayName("S3 同版本重复确认幂等: 200, 留痕不重复, 状态与标记不变")
    void s3RepeatConfirmSameVersionIsIdempotent() {
        String[] c = readyToConfirm();
        assertThat(code(postAs(supA, "/api/settle/pass", Map.of("id", c[0], "who", SUP_A_CONTACT))))
                .isEqualTo("OK");
        assertThat(code(postAs(supA, "/api/settle/pass", Map.of("id", c[0])))).isEqualTo("OK");
        assertThat(stepCount(c[0], "供应商确认", 2, 1)).isEqualTo(1);
        assertThat(applyStatus(c[0])).isEqualTo(2);
        assertThat(applyStatus(c[1])).isEqualTo(2);
        assertThat(applyRowFromApi(c[0])).containsEntry("supplierConfirmed", true);
        assertThat(applyRowFromApi(c[1])).containsEntry("supplierConfirmed", false);
        assertThat(messageCount(TPL_GM, gmUserId, c[0])).isZero();
    }

    @Test
    @DisplayName("S4 全批确认后整批到 3, 持 settle.approve 者只收一条 settle_apply_gm")
    void s4AllConfirmedAdvancesAndNotifiesGmOnce() {
        String[] c = readyToConfirm();
        assertThat(code(postAs(supA, "/api/settle/pass", Map.of("id", c[0], "who", SUP_A_CONTACT))))
                .isEqualTo("OK");
        assertThat(code(postAs(supB, "/api/settle/pass", Map.of("id", c[1], "who", SUP_B_CONTACT))))
                .isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(3);
        assertThat(applyStatus(c[1])).isEqualTo(3);
        assertThat(stepCount(c[0], "供应商确认", 2, 1)).isEqualTo(1);
        assertThat(stepCount(c[1], "供应商确认", 2, 1)).isEqualTo(1);
        assertThat(messageCount(TPL_GM, gmUserId, c[0])).isEqualTo(1);
        assertThat(messageCount(TPL_GM, gmUserId, c[1])).isZero();
    }

    @Test
    @DisplayName("S5 总经办→财务整批到 4→5, 财务一条 fin, 两行 settled_at 同落, 发起人一条 done、A/B 各一条")
    void s5GmAndFinanceAdvanceWholeBatch() {
        String[] c = readyToConfirm();
        postAs(supA, "/api/settle/pass", Map.of("id", c[0], "who", SUP_A_CONTACT));
        postAs(supB, "/api/settle/pass", Map.of("id", c[1], "who", SUP_B_CONTACT));
        assertThat(code(postAs(gmUser, "/api/settle/pass", Map.of("id", c[1])))).isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(4);
        assertThat(applyStatus(c[1])).isEqualTo(4);
        assertThat(stepCount(c[0], "总经办审批", 2, 1)).isEqualTo(1);
        assertThat(stepCount(c[1], "总经办审批", 2, 1)).isEqualTo(1);
        assertThat(messageCount(TPL_FIN, finUserId, c[0])).isEqualTo(1);
        assertThat(messageCount(TPL_FIN, finUserId, c[1])).isZero();
        assertThat(code(postAs(finUser, "/api/settle/pass", Map.of("id", c[0])))).isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(5);
        assertThat(applyStatus(c[1])).isEqualTo(5);
        assertThat(stepCount(c[0], "财务审批", 2, 1)).isEqualTo(1);
        assertThat(stepCount(c[1], "财务审批", 2, 1)).isEqualTo(1);
        Long settled = jdbc.queryForObject("select count(*) from settle_apply where code in (?, ?) "
                + "and settled_at is not null", Long.class, c[0], c[1]);
        Long distinct = jdbc.queryForObject("select count(distinct settled_at) from settle_apply "
                + "where code in (?, ?)", Long.class, c[0], c[1]);
        assertThat(settled).isEqualTo(2);
        assertThat(distinct).isEqualTo(1);
        // 冒烟账号兼发起人与 admin 角色: 代表行一条全 scope 命中 INITIATOR+ADMIN = 2 行;
        // 其余行只带 supplierId 仍命中 ADMIN (随发送粒度), 但不再发发起人
        assertThat(messageCount(TPL_DONE, smokeUserId, c[0])).isEqualTo(2);
        assertThat(messageCount(TPL_DONE, smokeUserId, c[1])).isEqualTo(1);
        assertThat(messageCount(TPL_DONE, supAUser, c[0])).isEqualTo(1);
        assertThat(messageCount(TPL_DONE, supBUser, c[1])).isEqualTo(1);
    }

    @Test
    @DisplayName("S6 商务角色持驳回点调 /reject → 200, 两行同到 6 ver+1, 同一份意见, 发起人一条 rejected")
    void s6BusinessRoleRejectsWholeBatch() {
        String[] c = createBatchBoth(false);
        String out = postAs(bizUser, "/api/settle/reject", Map.of("id", c[0], "note", "数量不符"));
        assertThat(code(out)).isEqualTo("OK");
        for (String code : c) {
            assertThat(applyStatus(code)).isEqualTo(6);
            assertThat(applyVersion(code)).isEqualTo(2);
            assertThat(applyNote(code)).isEqualTo("数量不符");
            assertThat(applyRejectNote(code)).isEqualTo("数量不符");
            assertThat(stepCount(code, "商务审批", 3, 2)).isEqualTo(1);
            assertThat(lastStepWho(code, "商务审批")).isEqualTo(BUSINESS_NAME);
        }
        // 冒烟账号兼发起人与 admin 角色: INITIATOR+ADMIN 两条, 但不因两家行变成四条
        assertThat(messageCount(TPL_REJECTED, smokeUserId, c[0])).isEqualTo(2);
        assertThat(messageCount(TPL_REJECTED, smokeUserId, c[1])).isZero();
        assertThat(messageCount(TPL_REJECTED, smokeUserId, "数量不符")).isEqualTo(2);
    }

    @Test
    @DisplayName("S7 门户供应商会话在状态 2 驳回 → 整批一起退回发起人 6")
    void s7PortalSupplierRejectReturnsWholeBatch() {
        String[] c = readyToConfirm();
        String out = postAs(supA, "/api/settle/reject", Map.of("id", c[0], "note", "门户驳回"));
        assertThat(code(out)).isEqualTo("OK");
        for (String code : c) {
            assertThat(applyStatus(code)).isEqualTo(6);
            assertThat(applyVersion(code)).isEqualTo(2);
            assertThat(applyNote(code)).isEqualTo("门户驳回");
            assertThat(stepCount(code, "供应商确认", 3, 2)).isEqualTo(1);
        }
        assertThat(messageCount(TPL_REJECTED, smokeUserId, c[0])).isEqualTo(2);
        assertThat(messageCount(TPL_REJECTED, smokeUserId, c[1])).isZero();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> steps = (List<Map<String, Object>>) applyRowFromApi(c[0]).get("steps");
        assertThat(steps.get(steps.size() - 1)).as("驳回留痕带操作人账号 (主站显示驳回方用)")
                .containsEntry("node", "供应商确认").containsEntry("ok", false)
                .containsEntry("who", "批门户甲").containsEntry("acct", supA);
    }

    @Test
    @DisplayName("S7b 供应商会话跨家驳回 → STL-0001, 整批状态/版本/留痕/通知全不变")
    void s7bSupplierCannotRejectOtherSupplierRow() {
        String[] c = readyToConfirm();
        assertThat(code(postAs(supB, "/api/settle/reject", Map.of("id", c[0], "note", "越权"))))
                .isEqualTo("STL-0001");
        for (String code : c) {
            assertThat(applyStatus(code)).isEqualTo(2);
            assertThat(applyVersion(code)).isEqualTo(1);
            assertThat(stepCount(code, "供应商确认", 3, 2)).isZero();
        }
        assertThat(messageCount(TPL_REJECTED, smokeUserId, c[0])).isZero();
        // 跨家在非链上态 (状态 1) 也先判归属: 不给对方探到状态/存在性的信号
        String[] draft = createBatchBoth(false);
        assertThat(code(postAs(supB, "/api/settle/reject", Map.of("id", draft[0], "note", "越权未进链"))))
                .isEqualTo("STL-0001");
        assertThat(applyStatus(draft[0])).isEqualTo(1);
        assertThat(applyStatus(draft[1])).isEqualTo(1);
    }

    @Test
    @DisplayName("S7c 供应商会话只能驳待供应商确认: 状态 1/3/4 驳回 → STL-0002; 内部角色不受闸")
    void s7cSupplierRejectOnlyAtPendingConfirmState() {
        String[] draft = createBatchBoth(false);
        assertThat(code(postAs(supA, "/api/settle/reject", Map.of("id", draft[0], "note", "未到确认"))))
                .isEqualTo("STL-0002");
        assertThat(applyStatus(draft[0])).isEqualTo(1);
        assertThat(applyVersion(draft[0])).isEqualTo(1);
        String[] c = readyToConfirm();
        assertThat(code(postAs(supA, "/api/settle/pass", Map.of("id", c[0], "who", SUP_A_CONTACT))))
                .isEqualTo("OK");
        assertThat(code(postAs(supB, "/api/settle/pass", Map.of("id", c[1], "who", SUP_B_CONTACT))))
                .isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(3);
        assertThat(code(postAs(supA, "/api/settle/reject", Map.of("id", c[0], "note", "已进总经办"))))
                .isEqualTo("STL-0002");
        assertThat(code(postAs(gmUser, "/api/settle/pass", Map.of("id", c[0])))).isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(4);
        assertThat(code(postAs(supA, "/api/settle/reject", Map.of("id", c[0], "note", "已进财务"))))
                .isEqualTo("STL-0002");
        assertThat(applyStatus(c[0])).isEqualTo(4);
        assertThat(applyVersion(c[0])).isEqualTo(1);
        assertThat(stepCount(c[0], "供应商确认", 3, 2)).isZero();
        // 内部角色 (admin) 不受供应商闸限制: 状态 4 仍可驳回
        assertThat(code(post("/api/settle/reject", Map.of("id", c[0], "note", "内部驳回"))))
                .isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(6);
    }

    @Test
    @DisplayName("S7d 供应商会话身份链断 (sid 解析不出) → STL-0001")
    void s7dBrokenSupplierIdentityRejected() {
        assertThat(userWithRole("bt_broken_sup", "断链供应商", "supplier", 1)).isPositive();
        String[] c = readyToConfirm();
        assertThat(code(postAs("bt_broken_sup", "/api/settle/reject", Map.of("id", c[0], "note", "断链"))))
                .isEqualTo("STL-0001");
        assertThat(applyStatus(c[0])).isEqualTo(2);
        assertThat(applyVersion(c[0])).isEqualTo(1);
        assertThat(stepCount(c[0], "供应商确认", 3, 2)).isZero();
    }

    /** 提交批 → 商务通过到 2 (两家都待供应商确认) */
    private String[] readyToConfirm() {
        String[] c = createBatchBoth(false);
        assertThat(code(postAs(bizUser, "/api/settle/pass", Map.of("id", c[0])))).isEqualTo("OK");
        assertThat(applyStatus(c[0])).isEqualTo(2);
        assertThat(applyStatus(c[1])).isEqualTo(2);
        return c;
    }
}
