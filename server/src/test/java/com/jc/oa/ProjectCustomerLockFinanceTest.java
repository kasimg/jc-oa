package com.jc.oa;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目所属客户永久锁定 (ADR 0014 / ticket 04): 项目报销、项目专项费用、开票、应收、客户回款
 * 分别独立触发锁定; 结清/归零/移除记录不解锁; 锁定后同客户日常维护仍可用.
 */
@Tag("data-safety")
class ProjectCustomerLockFinanceTest extends ProjectCustomerLockFinanceSupport {

    @Test
    @DisplayName("项目报销提交即锁定客户")
    void projectReimbursementLocksCustomer() {
        String name = "报销锁定项目" + sfx;
        String code = createSimpleProject(name);
        assertThat(locked(code)).isFalse();
        applyProjectReim(code, name, "680");
        assertThat(locked(code)).isTrue();
        assertThat(lockReasons(code)).contains("已发生项目报销");
        assertChangeBlocked(code, name, "已发生项目报销");
        int before = lockFacts(code, "reimbursement");
        jdbc.update("update reim_reimbursement set deleted = true where project_id = ?", pidOf(code));
        assertThat(lockFacts(code, "reimbursement")).isEqualTo(before);
        assertChangeBlocked(code, name, "已发生项目报销");
    }

    @Test
    @DisplayName("项目专项费用登记即锁定, 全额退款归零不解锁; 待归属费用不锁")
    void projectSpecialExpenseLocksAndRefundDoesNotUnlock() {
        String name = "专项费用项目" + sfx;
        String code = createSimpleProject(name);
        String pending = post("/api/expense/save", Map.of("kind", "pending", "attributionMonth", "2026-12",
                "occurredOn", "2026-12-10", "amount", "100", "remark", "待归属"));
        assertThat(read(pending, "$.code", String.class)).as(pending).isEqualTo("OK");
        assertThat(locked(code)).as("待归属费用不计入任何项目").isFalse();

        String expenseId = saveProjectExpense(code, "500");
        assertThat(locked(code)).isTrue();
        assertThat(lockReasons(code)).contains("已发生项目专项费用");
        assertChangeBlocked(code, name, "已发生项目专项费用");

        String refund = post("/api/expense/refund", Map.of("id", expenseId, "amount", "500",
                "refundDate", "2026-12-20", "reason", "全额退款"));
        assertThat(read(refund, "$.code", String.class)).as(refund).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select amount::text from fin_expense where code = ?",
                String.class, expenseId)).isEqualTo("0.00");
        assertThat(locked(code)).as("金额归零不解锁").isTrue();
        assertChangeBlocked(code, name, "已发生项目专项费用");
        jdbc.update("update fin_expense set deleted = true where code = ?", expenseId);
        assertChangeBlocked(code, name, "已发生项目专项费用");
    }

    @Test
    @DisplayName("无客户结算的开票独立锁定: 开票与生成应收均留原因")
    void invoiceLaunchWithoutSettlementLocks() {
        String name = "开票锁定项目" + sfx;
        String code = createSimpleProject(name);
        launchInvoice(code, "INV-LOCK-" + sfx, "106.00");
        assertThat(locked(code)).isTrue();
        assertThat(lockReasons(code)).contains("已发生开票", "已发生应收");
        assertChangeBlocked(code, name, "已发生开票", "已发生应收");
        jdbc.update("update fin_receivable set deleted = true where project_id = ?", pidOf(code));
        jdbc.update("update fin_invoice set deleted = true where project_id = ?", pidOf(code));
        assertThat(lockReasons(code)).contains("已发生开票", "已发生应收");
        assertChangeBlocked(code, name, "已发生开票", "已发生应收");
    }

    @Test
    @DisplayName("独立录入的应收单独锁定, 不依赖开票锁定")
    void manualReceivableLocksIndependently() {
        String name = "应收锁定项目" + sfx;
        String code = createSimpleProject(name);
        manualReceivable(code, "200");
        assertThat(locked(code)).isTrue();
        assertThat(lockReasons(code)).containsExactly("已发生应收");
        assertChangeBlocked(code, name, "已发生应收");
    }

    @Test
    @DisplayName("客户回款到账锁定且结清不解锁")
    void receiptLocksAndPaidDoesNotUnlock() {
        String name = "回款锁定项目" + sfx;
        String code = createSimpleProject(name);
        String ar = manualReceivable(code, "300");
        assertThat(lockReasons(code)).containsExactly("已发生应收");
        confirmReceipt(ar, "2026-12-15");
        assertThat(jdbc.queryForObject("select status from fin_receivable where code = ?",
                Integer.class, ar)).isEqualTo(2);
        assertThat(lockReasons(code)).contains("已发生应收", "已发生客户回款");
        assertChangeBlocked(code, name, "已发生客户回款");
        assertThat(lockFacts(code, "receipt")).isGreaterThan(0);
    }

    @Test
    @DisplayName("待归属与公司公共费用不锁客户, 仅项目专项费用锁定")
    void pendingAndPublicExpenseDoNotLock() {
        String name = "待归属公共项目" + sfx;
        String code = createSimpleProject(name);
        String pending = post("/api/expense/save", Map.of("kind", "pending", "attributionMonth", "2026-12",
                "occurredOn", "2026-12-10", "amount", "100"));
        assertThat(read(pending, "$.code", String.class)).as(pending).isEqualTo("OK");
        String pendingId = read(pending, "$.data.id", String.class);
        String toPublic = post("/api/expense/attribute", Map.of("id", pendingId, "kind", "public",
                "reason", "核实为公共支出"));
        assertThat(read(toPublic, "$.code", String.class)).as(toPublic).isEqualTo("OK");
        String pub = post("/api/expense/save", Map.of("kind", "public", "attributionMonth", "2026-12",
                "occurredOn", "2026-12-11", "amount", "200"));
        assertThat(read(pub, "$.code", String.class)).as(pub).isEqualTo("OK");
        assertThat(locked(code)).isFalse();
        assertThat(lockReasons(code)).isEmpty();

        String moved = post("/api/project/update", updateBase(code, name, altCustomer));
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
        assertThat(read(moved, "$.data.customer", String.class)).isEqualTo(altCustomer);
    }

    @Test
    @DisplayName("待归属费用确认转入项目时锁定, 再转出公共不解锁")
    void pendingExpenseAttributedToProjectLocksForever() {
        String name = "待归属转项目" + sfx;
        String code = createSimpleProject(name);
        String pending = post("/api/expense/save", Map.of("kind", "pending", "attributionMonth", "2026-12",
                "occurredOn", "2026-12-10", "amount", "100"));
        String pendingId = read(pending, "$.data.id", String.class);
        assertThat(locked(code)).isFalse();
        String moved = post("/api/expense/attribute", Map.of("id", pendingId, "kind", "project",
                "project", code, "attributionMonth", "2026-12", "reason", "确认由本项目承担"));
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
        assertThat(locked(code)).isTrue();
        assertThat(lockReasons(code)).containsExactly("已发生项目专项费用");
        String out = post("/api/expense/attribute", Map.of("id", pendingId, "kind", "public",
                "reason", "改判公共"));
        assertThat(read(out, "$.code", String.class)).as(out).isEqualTo("OK");
        assertThat(lockReasons(code)).containsExactly("已发生项目专项费用");
        assertChangeBlocked(code, name, "已发生项目专项费用");
    }

    private int lockFacts(String code, String lockType) {
        return jdbc.queryForObject("select count(*) from prj_customer_lock f "
                + "join prj_project p on p.id = f.project_id where p.code = ? and f.lock_type = ?",
                Integer.class, code, lockType);
    }
}
