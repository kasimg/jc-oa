package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Ticket 11 基地支出 AP 付款待办、追加收付流水与财务软作废集成及并发鉴权测试。
 */
@Tag("data-safety")
class BaseOperatingExpensePaymentTest extends BaseOperatingExpenseTestSupport {

    private static final String AP_TODO = "/api/base-operating/expense/ap-todo";
    private static final String PAYMENT_ADD = "/api/base-operating/expense/payment/add";
    private static final String FOLLOW_UP = "/api/base-operating/expense/follow-up";
    private static final String PAYABLE_VOID = "/api/base-operating/expense/payable/void";

    private String payACookie;
    private String payAllCookie;
    private String applicantCookie;

    @BeforeEach
    void setupPaymentUsers() {
        insertEmployee("boe_pay_a", "SEED-BOE-5", "甲基地财务", DEPT_A);
        grantPoints("boe_pay_a", "boe_role_payment", "menu:base-operating",
                "act:baseoperating.view", "act:baseoperating.payment");
        payACookie = loginSession("boe_pay_a", PASSWORD);

        insertEmployee("boe_pay_all", "SEED-BOE-6", "总部财务兼管", DEPT_HQ);
        grantPoints("boe_pay_all", "boe_role_payment_all", "menu:ap", "page:ap",
                "menu:base-operating", "act:baseoperating.payment");
        long payAllId = userIdOf("boe_pay_all");
        expJdbc.update("delete from base_user_scope where user_id = ?", payAllId);
        expJdbc.update("insert into base_user_scope (user_id, scope_mode) values (?, 'ALL')", payAllId);
        payAllCookie = loginSession("boe_pay_all", PASSWORD);

        insertEmployee("boe_applicant", "SEED-BOE-7", "甲基地普通申请人", DEPT_A);
        grantPoints("boe_applicant", "boe_role_applicant", "menu:approval", "page:approval");
        applicantCookie = loginSession("boe_applicant", PASSWORD);
        configureAmountBranchFlowDef();
    }

    @AfterEach
    void cleanupPayments() {
        cleanTables("base_expense_payment", "base_user_scope_item", "base_user_scope");
    }

    @Test
    @DisplayName("AP 付款待办状态流转: 待付款/少付/对平移出/退款重现/多付冲平 与 停止/恢复/自动恢复跟进")
    void apTodo_diffTransitions_stopResume_andAutoResumeOnRefund() {
        long filingId = extractId(postAs(opACookie, FILING_CREATE, Map.of(
                "baseId", enabledBaseA, "categoryId", firstCategoryId(), "amount", "3000.00",
                "occurredOn", "2026-11-01", "reason", "仅备案不进AP")));
        long expA = createApprovedPayable(opACookie, enabledBaseA, "30000.00", "11月设备采购");
        long expB = createApprovedPayable(opACookie, enabledBaseA, "30000.00", "11月宽带费");

        verifyInitialApTodo(filingId, expA, expB);
        verifyUnderpayStopAndManualResume(expA);
        verifySettleRefundReopenAndAutoResume(expA);
        verifyOverpayAndRefundSettle(expB);
    }

    private void verifyInitialApTodo(long filingId, long expA, long expB) {
        List<Map<String, Object>> initTodos = rows(fetchAs(AP_TODO + "?baseId=" + enabledBaseA, payAllCookie));
        assertThat(initTodos).extracting(r -> Long.parseLong(String.valueOf(r.get("id"))))
                .containsExactlyInAnyOrder(expA, expB).doesNotContain(filingId);
        Map<String, Object> todoA = findById(initTodos, expA);
        assertThat(String.valueOf(todoA.get("paymentStatus"))).isEqualTo("待付款");
        assertThat(String.valueOf(todoA.get("netPaid"))).isEqualTo("0.00");
        assertThat(String.valueOf(todoA.get("diffAmount"))).isEqualTo("-30000.00");
    }

    private void verifyUnderpayStopAndManualResume(long expA) {
        assertThat(code(addPay(payACookie, expA, "2026-11-10", "28000.00", "工行-001", "SN-A-1", "首笔付款")))
                .isEqualTo("OK");
        Map<String, Object> underA = findById(rows(fetchAs(AP_TODO, payACookie)), expA);
        assertThat(String.valueOf(underA.get("paymentStatus"))).isEqualTo("少付");
        assertThat(String.valueOf(underA.get("diffAmount"))).isEqualTo("-2000.00");

        assertThat(code(postAs(payACookie, FOLLOW_UP, Map.of(
                "expenseId", expA, "stopped", true, "note", "尾款下月核销")))).isEqualTo("OK");
        assertThat(todoIds(payACookie)).doesNotContain(expA);

        List<Map<String, Object>> diffList = rows(
                fetchAs(EXP_LIST + "?baseId=" + enabledBaseA + "&hasDiff=true", viewACookie));
        Map<String, Object> stoppedRow = findById(diffList, expA);
        assertThat(String.valueOf(stoppedRow.get("diffAmount"))).isEqualTo("-2000.00");
        assertThat(Boolean.parseBoolean(String.valueOf(stoppedRow.get("followUpStopped")))).isTrue();

        assertThat(code(postAs(payACookie, FOLLOW_UP, Map.of(
                "expenseId", expA, "stopped", false, "note", "恢复核销")))).isEqualTo("OK");
        assertThat(todoIds(payACookie)).contains(expA);
    }

    private void verifySettleRefundReopenAndAutoResume(long expA) {
        assertThat(code(addPay(payACookie, expA, "2026-11-12", "2000.00", "工行-001", "SN-A-2", "补齐尾款")))
                .isEqualTo("OK");
        assertThat(todoIds(payACookie)).doesNotContain(expA);
        assertThat(code(addPay(payACookie, expA, "2026-11-15", "-500.00", "工行-001", "SN-A-3", "供应商退款")))
                .isEqualTo("OK");
        Map<String, Object> reopenedA = findById(rows(fetchAs(AP_TODO, payACookie)), expA);
        assertThat(String.valueOf(reopenedA.get("paymentStatus"))).isEqualTo("少付");
        assertThat(String.valueOf(reopenedA.get("diffAmount"))).isEqualTo("-500.00");

        assertThat(code(postAs(payACookie, FOLLOW_UP, Map.of("expenseId", expA, "stopped", true, "note", "暂不追"))))
                .isEqualTo("OK");
        assertThat(code(addPay(payACookie, expA, "2026-11-16", "-500.00", "工行-001", "SN-A-4", "再次退款")))
                .isEqualTo("OK");
        Map<String, Object> autoResumed = findById(rows(fetchAs(AP_TODO, payACookie)), expA);
        assertThat(String.valueOf(autoResumed.get("diffAmount"))).isEqualTo("-1000.00");
        assertThat(Boolean.parseBoolean(String.valueOf(autoResumed.get("followUpStopped")))).isFalse();

        assertThat(code(postAs(payACookie, FOLLOW_UP, Map.of("expenseId", expA, "stopped", true, "note", "停止"))))
                .isEqualTo("OK");
        assertThat(code(addPay(payACookie, expA, "2026-11-17", "1000.00", "工行-001", "SN-A-5", "补足")))
                .isEqualTo("OK");
        assertThat(todoIds(payACookie)).doesNotContain(expA);
        String settledDetail = fetchAs(EXP_DETAIL + "?id=" + expA, payACookie);
        assertThat(JsonPath.<Boolean>read(settledDetail, "$.data.rows[0].inTodo")).isFalse();
        assertThat(JsonPath.<Boolean>read(settledDetail, "$.data.rows[0].followUpStopped")).isFalse();
        assertThat(JsonPath.<String>read(settledDetail, "$.data.rows[0].paymentStatus")).isEqualTo("已对平");
    }

    private void verifyOverpayAndRefundSettle(long expB) {
        assertThat(code(addPay(payACookie, expB, "2026-11-11", "32000.00", "招行-002", "SN-B-1", "多付")))
                .isEqualTo("OK");
        Map<String, Object> overB = findById(rows(fetchAs(AP_TODO, payACookie)), expB);
        assertThat(String.valueOf(overB.get("paymentStatus"))).isEqualTo("多付");
        assertThat(String.valueOf(overB.get("diffAmount"))).isEqualTo("2000.00");
        assertThat(code(addPay(payACookie, expB, "2026-11-14", "-2000.00", "招行-002", "SN-B-2", "退多付")))
                .isEqualTo("OK");
        assertThat(todoIds(payACookie)).doesNotContain(expB);
    }

    @Test
    @DisplayName("流水防重、权限4隔离、跨基地隔离与申请人可查付款进度")
    void paymentSerialDedup_authIsolation_andApplicantProgress() {
        long expA = createApprovedPayable(applicantCookie, enabledBaseA, "5000.00", "申请人差旅采购");
        long filingA = extractId(postAs(opACookie, FILING_CREATE, Map.of(
                "baseId", enabledBaseA, "categoryId", firstCategoryId(), "amount", "200.00",
                "occurredOn", "2026-11-01", "reason", "仅备案")));

        assertThat(code(addPay(payACookie, filingA, "2026-11-10", "200.00", "工行", "SN-FIL-1", "")))
                .isEqualTo("BASEOP-1023");
        assertThat(code(addPay(payACookie, expA, "2026-11-10", "0", "工行", "SN-ZERO-1", "")))
                .isEqualTo("BASEOP-1024");
        verifyPointAndCrossBaseGuards(expA);
        verifySerialDedupAndApplicantDetail(expA);
    }

    private void verifyPointAndCrossBaseGuards(long expA) {
        assertThat(statusOf(opACookie, PAYMENT_ADD, Map.of(
                "expenseId", expA, "paidOn", "2026-11-10", "amount", "1000.00",
                "payAccount", "工行", "serialNo", "SN-NOAUTH-1"))).isEqualTo(403);
        assertThat(statusOf(viewACookie, FOLLOW_UP, Map.of("expenseId", expA, "stopped", true))).isEqualTo(403);
        assertThat(statusOf(opACookie, PAYABLE_VOID, Map.of("id", expA, "reason", "越权作废"))).isEqualTo(403);

        long expB = createApprovedPayable(payAllCookie, enabledBaseB, "1000.00", "乙基地支出");
        assertThat(code(addPay(payACookie, expB, "2026-11-10", "500.00", "工行", "SN-CROSS-1", "")))
                .isEqualTo("BASEOP-1001");
    }

    private void verifySerialDedupAndApplicantDetail(long expA) {
        assertThat(code(addPay(payACookie, expA, "2026-11-10", "3000.00", "工行-8888", "SN-UNIQ-1", "一期款")))
                .isEqualTo("OK");
        assertThat(code(addPay(payACookie, expA, "2026-11-10", "2000.00", "工行-8888", "SN-UNIQ-1", "重复提交")))
                .isEqualTo("BASEOP-1026");

        String appDetail = fetchAs(EXP_DETAIL + "?id=" + expA, applicantCookie);
        assertThat(code(appDetail)).isEqualTo("OK");
        assertThat((String) JsonPath.parse(appDetail).read("$.data.rows[0].paymentStatus")).isEqualTo("少付");
        assertThat((String) JsonPath.parse(appDetail).read("$.data.rows[0].netPaid")).isEqualTo("3000.00");
        assertThat((String) JsonPath.parse(appDetail).read("$.data.rows[0].diffAmount")).isEqualTo("-2000.00");
        List<Map<String, Object>> payments = JsonPath.parse(appDetail).read("$.data.rows[0].payments");
        assertThat(payments).hasSize(1);
        assertThat(String.valueOf(payments.get(0).get("serialNo"))).isEqualTo("SN-UNIQ-1");

        long approvalFormId = expJdbc.queryForObject(
                "select approval_form_id from base_operating_expense where id = ?", Long.class, expA);
        assertThat(approvalFormId).isNotNull();
        assertThat(JsonPath.<String>read(fetchAs(EXP_DETAIL + "?approvalFormId=" + approvalFormId, applicantCookie),
                "$.data.rows[0].paymentStatus")).isEqualTo("少付");

        expJdbc.update("update hros_employee set department_id = ? where sys_user_id = ?",
                DEPT_HQ, userIdOf("boe_applicant"));
        assertThat(JsonPath.<String>read(fetchAs(EXP_DETAIL + "?approvalFormId=" + approvalFormId, applicantCookie),
                "$.data.rows[0].netPaid")).isEqualTo("3000.00");

        insertEmployee("boe_other_user", "SEED-BOE-8", "其他普通员工", DEPT_A);
        grantPoints("boe_other_user", "boe_role_applicant", "menu:approval", "page:approval");
        String otherCookie = loginSession("boe_other_user", PASSWORD);
        assertThat(code(fetchAs(EXP_DETAIL + "?approvalFormId=" + approvalFormId, otherCookie)))
                .isEqualTo("BASEOP-1007");
    }

    @Test
    @DisplayName("财务软作废: 无流水可作废且退台账/待办; 有流水即使全额退款归零仍禁作废; 与首笔流水并发互斥")
    void financeVoid_requiresZeroPaymentHistory_andConcurrentMutexWithFirstPayment() throws Exception {
        verifyVoidWhenNoPayment();
        verifyVoidBlockedAfterFullRefund();
        verifyConcurrentVoidVsFirstPayment();
    }

    private void verifyVoidWhenNoPayment() {
        long expVoidable = createApprovedPayable(opACookie, enabledBaseA, "4000.00", "收款账号有误待重提");
        assertThat(code(postAs(payACookie, PAYABLE_VOID, Map.of("id", expVoidable, "reason", "收款账号有误"))))
                .isEqualTo("OK");
        assertThat(todoIds(payACookie)).doesNotContain(expVoidable);
        assertThat(code(addPay(payACookie, expVoidable, "2026-11-12", "1000.00", "工行", "SN-AFTER-VOID", "")))
                .isEqualTo("BASEOP-1019");
        assertThat(code(postAs(payACookie, PAYABLE_VOID, Map.of("id", expVoidable, "reason", "重复"))))
                .isEqualTo("BASEOP-1019");
    }

    private void verifyVoidBlockedAfterFullRefund() {
        long expZeroed = createApprovedPayable(opACookie, enabledBaseA, "1000.00", "已付后全额退回");
        assertThat(code(addPay(payACookie, expZeroed, "2026-11-10", "1000.00", "工行", "SN-Z-1", "付款")))
                .isEqualTo("OK");
        assertThat(code(addPay(payACookie, expZeroed, "2026-11-11", "-1000.00", "工行", "SN-Z-2", "全额退回")))
                .isEqualTo("OK");
        assertThat(code(postAs(payACookie, PAYABLE_VOID, Map.of("id", expZeroed, "reason", "尝试作废归零单"))))
                .isEqualTo("BASEOP-1028");
    }

    private void verifyConcurrentVoidVsFirstPayment() throws Exception {
        long expRace = createApprovedPayable(opACookie, enabledBaseA, "2500.00", "并发互斥单");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Future<String> voidFut = pool.submit(() -> {
                ready.countDown();
                go.await();
                return code(postAs(payACookie, PAYABLE_VOID, Map.of("id", expRace, "reason", "并发作废")));
            });
            Future<String> payFut = pool.submit(() -> {
                ready.countDown();
                go.await();
                return code(addPay(payACookie, expRace, "2026-11-12", "2500.00", "工行", "SN-RACE-1", "并发付款"));
            });
            ready.await();
            go.countDown();

            String voidCode = voidFut.get();
            String payCode = payFut.get();
            assertThat(List.of(voidCode, payCode)).containsExactlyInAnyOrder("OK",
                    "OK".equals(voidCode) ? "BASEOP-1019" : "BASEOP-1028");
            Boolean voided = expJdbc.queryForObject(
                    "select voided from base_operating_expense where id = ?", Boolean.class, expRace);
            Integer payCount = expJdbc.queryForObject(
                    "select count(*) from base_expense_payment where expense_id = ?", Integer.class, expRace);
            assertThat(voided).isEqualTo("OK".equals(voidCode));
            assertThat(payCount).isEqualTo("OK".equals(voidCode) ? 0 : 1);
        } finally {
            pool.shutdownNow();
        }
    }

    private List<Long> todoIds(String cookie) {
        return rows(fetchAs(AP_TODO, cookie)).stream().map(r -> Long.parseLong(String.valueOf(r.get("id")))).toList();
    }

    private long createApprovedPayable(String cookie, long baseId, String amount, String reason) {
        long formId = extractFormId(submitExpenseApproval(cookie, baseId, "房租", amount,
                "2026-11-05", "2026-11", reason, "镇江嘉创", "园区物业", "招商银行", "62140001", "2026-11-20"));
        assertThat(code(postAs(approver1Cookie, APPROVE_PATH, Map.of("id", String.valueOf(formId))))).isEqualTo("OK");
        if (new BigDecimal(amount).compareTo(new BigDecimal("1000")) > 0) {
            assertThat(code(postAs(approver2Cookie, APPROVE_PATH, Map.of("id", String.valueOf(formId))))).isEqualTo("OK");
        }
        return expJdbc.queryForObject("select id from base_operating_expense where approval_form_id = ? and deleted = false", Long.class, formId);
    }

    private String addPay(String cookie, long expenseId, String paidOn, String amount, String payAccount, String serialNo, String remark) {
        return postAs(cookie, PAYMENT_ADD, Map.of("expenseId", expenseId, "paidOn", paidOn,
                "amount", new BigDecimal(amount), "payAccount", payAccount, "serialNo", serialNo, "remark", remark,
                "attachments", List.of(Map.of("name", "回单.pdf", "size", 100, "type", "application/pdf", "path", "baseop/pay-receipt.pdf"))));
    }

    private Map<String, Object> findById(List<Map<String, Object>> list, long id) {
        return list.stream().filter(r -> Long.parseLong(String.valueOf(r.get("id"))) == id)
                .findFirst().orElseThrow(() -> new AssertionError("Missing expense id=" + id));
    }
}
