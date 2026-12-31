package com.jc.oa.permission;

import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.settle.SettleConstants;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 金矩阵守卫格 (自 {@link PermissionGoldenMatrixTest} 拆出, checkstyle 300 行上限倒逼用例拆类,
 * SettleTestSupport 同款纪律): 管理员全通格 + 两枚负格 (SRC 黄金表纪律「负格也钉」)。
 * 抽取口径与主表同一份样例行 ({@link PermissionGoldenMatrixTest#SAMPLE_TABLES}), 登记表换格
 * 登记仍在主表类头注。
 */
@Tag("data-safety")
class PermissionMatrixGuardsTest {

    private final PermissionPolicy policy = new PermissionPolicy();
    private final BootstrapNarrower narrower = new BootstrapNarrower(policy);

    @Test
    @DisplayName("管理员视角全通且行原样 (批 2 换格时这一格同样不许悄悄改)")
    void adminSeesEverything() {
        Map<String, Object> tables = PermissionGoldenMatrixTest.SAMPLE_TABLES;
        Map<String, Object> narrowed = NarrowForTests.narrow(narrower, tables,
                new RoleView("admin", "admin", true, "all", List.of(), "管理员"));
        assertThat(narrowed.keySet()).containsExactlyInAnyOrderElementsOf(tables.keySet());
        narrowed.forEach((key, rows) -> assertThat(rows).isSameAs(tables.get(key)));
    }

    @Test
    @DisplayName("未登记进 policy 的键一律不发 —— 新表忘了配 ACL 时要读不到, 不能默认放行")
    void unknownKeyDenied() {
        Map<String, Object> tables = new LinkedHashMap<>(PermissionGoldenMatrixTest.SAMPLE_TABLES);
        tables.put("__不存在的键", List.of(Map.of("id", "x")));
        assertThat(NarrowForTests.narrow(narrower, tables, new RoleView("admin", "admin", true, "all", List.of(), "管理员")))
                .doesNotContainKey("__不存在的键");
    }

    @Test
    @DisplayName("审批域 12 读键换格登记 (2026-12-22 供应商审批候选收口): denyBases 均含 supplier")
    void approvalKeysDeniedForSupplierPinned() {
        List<String> approvalKeys = List.of("approvalCandidates", "approvalBaseCandidates",
                "approvalCoAccountCandidates", "approvalProjectCandidates", "approvalCustomType",
                "approvalDetail", "approvalFlowDef", "approvalHandled", "approvalMine",
                "approvalPatchCardUsage", "approvalRoutes", "approvalTodo");
        for (String key : approvalKeys) {
            assertThat(policy.readRule(key).denyBases()).as("policy " + key).containsExactly("supplier");
        }
    }

    @Test
    @DisplayName("settleCustomerMonths 读键换格登记 (客户对账改版 2026-12-22): denyBases=supplier / scope=serverFiltered")
    void settleCustomerMonthsKeyPinned() {
        assertThat(policy.readRule("settleCustomerMonths").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("settleCustomerMonths").scope()).isEqualTo("serverFiltered");
    }

    @Test
    @DisplayName("ticket 06 供应商应付/余额读键 (ADR 0027): 均 serverFiltered, 无非供应商 denyBases")
    void settlePayableKeysPinned() {
        assertThat(policy.readRule("settlePayableRows").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("settlePayableRows").scope()).isEqualTo("serverFiltered");
        assertThat(policy.readRule("settleSupplierBalances").denyBases()).isEmpty();
        assertThat(policy.readRule("settleSupplierBalances").scope()).isEqualTo("serverFiltered");
    }

    @Test
    @DisplayName("ticket 07 逐票差异读键与写点 (ADR 0027): reconInvoiceDiffs=serverFiltered/supplier 禁; confirm 仅 reconcile.confirm")
    void reconDiffKeysPinned() {
        assertThat(policy.readRule("reconInvoiceDiffs").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("reconInvoiceDiffs").scope()).isEqualTo("serverFiltered");
        assertThat(policy.writeAcl().get("/api/reconcile/diff-explain").points()).containsExactly("reconcile.explain");
        assertThat(policy.writeAcl().get("/api/reconcile/diff-confirm").points()).containsExactly("reconcile.confirm");
        assertThat(policy.writeAcl().get("/api/reconcile/diff-confirm").bases()).containsExactly("admin");
        assertThat(policy.writeAcl().get("/api/reconcile/diff-recheck").points())
                .containsExactlyInAnyOrder("reconcile.explain", "reconcile.confirm");
        assertThat(policy.writeAcl().get("/api/ar/invoice-unlink").points()).containsExactly("ar.invoice");
        assertThat(policy.fieldAcl("reconInvoiceDiffs").hide())
                .containsExactly("confirmedDiff", "diffAmount", "invoiceAmount", "linkedAmount", "snapshots");
    }

    @Test
    @DisplayName("ticket 05 客户回款到账读键 (ADR 0027): receipts=scope serverFiltered / 无 denyBases")
    void receiptsKeyPinned() {
        assertThat(policy.readRule("receipts").denyBases()).isEmpty();
        assertThat(policy.readRule("receipts").scope()).isEqualTo("serverFiltered");
        assertThat(policy.writeAcl().get("/api/ar/confirm-pay-batch").points()).containsExactly("ar.receipt");
    }

    @Test
    @DisplayName("ticket 08 项目月度对账台账/主体汇总读键 (ADR 0027): 均 supplier 禁 + serverFiltered")
    void reconcileKeysPinned() {
        assertThat(policy.readRule("reconcileLedger").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("reconcileLedger").scope()).isEqualTo("serverFiltered");
        assertThat(policy.readRule("reconcileEntitySummary").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("reconcileEntitySummary").scope()).isEqualTo("serverFiltered");
        assertThat(policy.readRule("reconcileExceptions").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("reconcileExceptions").scope()).isEqualTo("serverFiltered");
        assertThat(policy.fieldAcl("reconcileExceptions").hide()).contains("invoiceAmount",
                "linkedAmount", "diffAmount", "customerSettledAmount", "snapshots", "customerName");
        assertThat(policy.writeAcl().get("/api/reconcile/export").points())
                .containsExactly("reconcile.export");
    }

    @Test
    @DisplayName("ticket 02 报销归属月调整: 财务点 reim.finance 写端点登记")
    void reimAttributionMonthPointPinned() {
        assertThat(policy.writeAcl().get("/api/reim/attribution-month").points())
                .containsExactly("reim.finance");
    }

    @Test
    @DisplayName("ticket 07 项目全期预估读键与写点 (ADR 0027): projectForecast=serverFiltered/supplier 禁; 收入侧 HIDE; 三写端点同挂 projectForecast.edit")
    void projectForecastKeysPinned() {
        assertThat(policy.readRule("projectForecast").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("projectForecast").scope()).isEqualTo("serverFiltered");
        assertThat(policy.fieldAcl("projectForecast").hide()).contains("revenueOriginalAmount",
                "revenueConfirmedAmount", "revenueRemainingAmount", "revenueLatestAmount",
                "revenueDeviationAmount", "revenueAdjustments", "expectedBalanceAmount",
                "confirmedBalanceAmount", "resultState", "resultStateText");
        assertThat(policy.fieldAcl("projectForecast").visible()).contains("expenseOriginalAmount",
                "expenseConfirmedAmount", "expenseRemainingAmount", "expenseLatestAmount",
                "expenseDeviationAmount", "expenseAdjustments", "supplierCostAmount",
                "otherExpenseAmount", "internalBaseCostAmount");
        for (String path : List.of("/api/projectForecast/original",
                "/api/projectForecast/remaining", "/api/projectForecast/confirm")) {
            assertThat(policy.writeAcl().get(path).points()).containsExactly("projectForecast.edit");
        }
    }

    @Test
    @DisplayName("ticket 05 费用读键与写点 (ADR 0027): expenses=serverFiltered/supplier 禁; 六写端点复用 cost.edit")
    void expenseKeysPinned() {
        assertThat(policy.readRule("expenses").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("expenses").scope()).isEqualTo("serverFiltered");
        for (String action : List.of("save", "attribute", "correct", "refund", "pay", "link")) {
            assertThat(policy.writeAcl().get("/api/expense/" + action).points())
                    .as(action).containsExactly("cost.edit");
        }
    }

    @Test
    @DisplayName("ticket 03 询报价读键与写点 (ADR 0027): inquiries=supplier 禁 + act:inquiry.view 显式点控制; 三写明点同挂 inquiry.edit")
    void inquiryKeysPinned() {
        assertThat(policy.readRule("inquiries").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("inquiries").scope()).isEqualTo("all");
        assertThat(policy.fieldAcl("inquiries").hide())
                .containsExactly("customerName", "quoteAmount", "quotePrice");
        for (String path : List.of("/api/inquiry/save", "/api/inquiry/lost", "/api/inquiry/link")) {
            assertThat(policy.writeAcl().get(path).points()).containsExactly("inquiry.edit");
            assertThat(policy.writeAcl().get(path).bases()).containsExactly("admin");
        }
    }

    @Test
    @DisplayName("ticket 08 经营总览与分析读键 (ADR 0027): 均 serverFiltered/supplier 禁; 客户侧金额与收入预估 HIDE")
    void operatingKeysPinned() {
        assertThat(policy.readRule("operatingOverview").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("operatingOverview").scope()).isEqualTo("serverFiltered");
        assertThat(policy.readRule("operatingAnalysis").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("operatingAnalysis").scope()).isEqualTo("serverFiltered");
        assertThat(policy.fieldAcl("operatingOverview").hide()).contains(
                "revenueLatestAmount", "expectedBalanceAmount", "projectReceivable", "projectBalance",
                "customerReceived", "supplierPaidCash", "supplierActualUnpaid", "pendingExpenseAmount",
                "publicExpenseAmount", "customerName");
        assertThat(policy.fieldAcl("operatingOverview").visible()).contains("supplierPayable",
                "supplierPaid", "otherPayable", "projectPayable", "internalBaseCost",
                "projectUnsettled", "expenseCashPaid");
        assertThat(policy.fieldAcl("operatingAnalysis").hide()).contains("revenueLatestAmount",
                "projectReceivable", "projectBalance", "supplierPaidCash", "supplierActualUnpaid",
                "expenseAmount", "customerReceived");
        assertThat(policy.fieldAcl("operatingAnalysis").visible()).contains("supplierPayable",
                "supplierPaid", "internalBaseCost", "projectUnsettled", "expenseCashPaid");
    }

    @Test
    @DisplayName("ticket 09 经营看板个人视图: operatingSavedViews=supplier 禁/scope=serverFiltered; 保存删除挂 operating.view; 导出挂 operating.export")
    void operatingBoardViewAndExportKeysPinned() {
        assertThat(policy.readRule("operatingSavedViews").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("operatingSavedViews").scope()).isEqualTo("serverFiltered");
        assertThat(policy.writeAcl().get("/api/operatingView/save").points())
                .containsExactly("operating.view");
        assertThat(policy.writeAcl().get("/api/operatingView/delete").points())
                .containsExactly("operating.view");
        assertThat(policy.writeAcl().get("/api/operating/export").points())
                .containsExactly("operating.export");
    }

    @Test
    @DisplayName("ticket 06 历史计价台账 (ADR 0027): pricingHistory=supplier 禁, scope=serverFiltered; 导出挂 pricingHistory.export; 字段 HIDE 客户侧")
    void pricingHistoryKeysPinned() {
        assertThat(policy.readRule("pricingHistory").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("pricingHistory").scope()).isEqualTo("serverFiltered");
        assertThat(policy.fieldAcl("pricingHistory").hide())
                .containsExactly("arPrice", "customerAmount", "customerName");
        assertThat(policy.writeAcl().get("/api/pricingHistory/export").points())
                .containsExactly("pricingHistory.export");
        assertThat(policy.writeAcl().get("/api/pricingHistory/export").bases()).containsExactly("admin");
    }

    @Test
    @DisplayName("ticket 06 权限面收口: settleMonths 读键/旧页签与付款许可点下线; Word 下载读点集与驳回挂点重钉")
    void settleMonthPermitAndNewGuardsPinned() {
        assertThat(policy.readAcl()).doesNotContainKey("settleMonths");
        assertThat(policy.allPoints()).doesNotContain("settle.permit", "settle.tab.projMonth", "settle.tab.payMonth");
        assertThat(SettleConstants.SETTLE_READ_POINTS).doesNotContain("settle.permit").containsExactlyInAnyOrder(
                "settle.apply", "settle.bizApprove", "settle.confirm", "settle.approve", "settle.finApprove",
                "settle.reject", "settle.pay", "settle.urge", "bill.upload", "bill.confirm", "bill.note");
        assertThat(policy.writeAcl().get("/api/settle/reject").points()).containsExactly("settle.reject");
    }

    @Test
    @DisplayName("角色为 null 一律不发 —— 身份解析失败不能变成放行")
    void nullRoleDenied() {
        assertThat(NarrowForTests.narrow(narrower, PermissionGoldenMatrixTest.SAMPLE_TABLES, null)).isEmpty();
    }
}
