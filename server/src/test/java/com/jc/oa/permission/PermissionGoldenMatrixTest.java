package com.jc.oa.permission;

import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.system.sysadmin.SysadminConstants;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 权限金矩阵 —— RBAC 迁移与权限收敛验收标准 (设计稿 §9 批 1「金矩阵单测」)。
 * <p>逐格断言 (禁抽查); 期望集合即登记表, 改格须同步登记说明。
 * 批 3 挂 @RequiresPoint 清零 WARN; 批 4 data_scope 事实化; FA2 末刀收窄链退役改序列化层 @Masked;
 * FA3 刀1/刀2 词表收口与 sys_field_data 基线行同源; 2026-11-07 供应商身份链断按角色全改 DENIED (fail-closed)。</p>
 */
@Tag("data-safety") class PermissionGoldenMatrixTest {
    private final PermissionPolicy policy = new PermissionPolicy();
    private final BootstrapNarrower narrower = new BootstrapNarrower(policy);
    /** 收窄链看到的行 (金额键+客户名/简称/代号+mine 谓词四组代表形) */
    static final Map<String, Object> SAMPLE_TABLES = sampleTables();
    /** 财务+管理员+三总监专属键 (从严刀 D3②b readRoles 白名单, 用户拍板 2026-11-07) 的整键拦除面 */
    private static final List<String> NOT_FIN_LEADERS = List.of("business", "pm", "pdirector", "hr", "supplier", "employee");
    /** 资产四键 (固资数据权限刀 2026-12-17) 整键拦除面: 白名单六角色, 名单外全拦 (finance 先不动) */
    private static final List<String> NOT_ASSET_ADMINS = List.of("business", "pm", "supplier", "employee", "finance");
    private static final List<String> SUP = List.of("supplier");
    /** ADR 0027 (工单 08): 退役所有非供应商 denyBases 与硬编码 readRoles，本表仅保留外部 supplier 基线整键拦除 */
    private static final Map<String, List<String>> DENY_TABLE = Map.ofEntries(
            Map.entry("customers", SUP), Map.entry("customerTabs", SUP), Map.entry("custMap", SUP),
            Map.entry("contractTabs", SUP), Map.entry("reimTabs", SUP), Map.entry("settleBillTabs", SUP),
            Map.entry("inquiries", SUP), Map.entry("pricingHistory", SUP),
            Map.entry("kbfiles", SUP), Map.entry("kbfileAssignOptions", SUP), Map.entry("kbfiletree", SUP),
            Map.entry("task", SUP), Map.entry("report", SUP), Map.entry("baseInfo", SUP), Map.entry("baseTask", SUP),
            Map.entry("baseTaskView", SUP), Map.entry("baseTaskDaily", SUP), Map.entry("baseTaskSettle", SUP),
            Map.entry("baseFillOverview", SUP), Map.entry("baseSettleRecon", SUP), Map.entry("baseTaskDailyLog", SUP),
            Map.entry("baseOperatingBases", SUP), Map.entry("baseOperatingRoster", SUP), Map.entry("baseOperatingUserScope", SUP),
            Map.entry("baseOperatingAttGroups", SUP), Map.entry("baseOperatingAttGroup", SUP), Map.entry("baseOperatingAttShifts", SUP),
            Map.entry("baseOperatingAttSchedules", SUP), Map.entry("baseOperatingAttScheduleLeaves", SUP),
            Map.entry("baseOperatingAttSchedulePlans", SUP), Map.entry("baseOperatingAttMatrix", SUP),
            Map.entry("baseOperatingAttDailyAdjustLogs", SUP), Map.entry("baseOperatingAttMonthlies", SUP),
            Map.entry("baseOperatingAttMonthly", SUP), Map.entry("baseOperatingExpenseCategories", SUP),
            Map.entry("baseOperatingExpenses", SUP), Map.entry("baseOperatingExpenseDetail", SUP),
            Map.entry("baseOperatingExpenseApTodo", SUP), Map.entry("baseOperatingTasks", SUP), Map.entry("baseOperatingSelfTasks", SUP),
            Map.entry("baseOperatingSelfTaskDailyLogs", SUP), Map.entry("baseOperatingTaskOptions", SUP), Map.entry("baseOperatingTaskDetail", SUP),
            Map.entry("baseOperatingTaskRecon", SUP), Map.entry("baseOperatingTaskDailyLogs", SUP),
            Map.entry("baseOperatingInternalSettlements", SUP), Map.entry("baseOperatingInternalSettleOptions", SUP),
            Map.entry("baseOperatingInternalSettleDetail", SUP), Map.entry("baseOperatingInternalSettleLogs", SUP),
            Map.entry("baseOperatingPayrollItems", SUP), Map.entry("baseOperatingPayrollTemplates", SUP),
            Map.entry("baseOperatingPayrollTemplateOptions", SUP), Map.entry("baseOperatingPayrollTemplate", SUP),
            Map.entry("baseOperatingPayrollGroupOptions", SUP), Map.entry("baseOperatingPayrollAttGroupOptions", SUP),
            Map.entry("baseOperatingPayrollGroup", SUP), Map.entry("baseOperatingPayrollArchives", SUP),
            Map.entry("baseOperatingPayrollArchiveGrid", SUP), Map.entry("baseOperatingPayrollArchive", SUP),
            Map.entry("baseOperatingPayrollMonthlies", SUP), Map.entry("baseOperatingPayrollMonthly", SUP),
            Map.entry("baseOperatingPayrollMonthlyGrid", SUP), Map.entry("baseOperatingPayrollMonthlyEditLog", SUP),
            Map.entry("baseOperatingPayrollMonthlyStats", SUP), Map.entry("baseOperatingPayrollOpLogs", SUP),
            Map.entry("baseOperatingPayrollPerfRules", SUP), Map.entry("baseOperatingPayrollPerfRuleLogs", SUP),
            Map.entry("baseOperatingPayrollPerfSnapshot", SUP), Map.entry("baseOperatingPayrollSlipBatches", SUP),
            Map.entry("baseOperatingPayrollSlipBatch", SUP), Map.entry("baseOperatingPayrollSlipCandidates", SUP),
            Map.entry("baseOperatingPayrollSlipFeedbacks", SUP), Map.entry("baseOperatingPayrollSlipStats", SUP),
            Map.entry("baseOperatingPayrollPayBatches", SUP), Map.entry("baseOperatingPayrollPayBatch", SUP),
            Map.entry("baseOperatingPayrollPayCandidates", SUP), Map.entry("baseOperatingAdjustments", SUP),
            Map.entry("baseOperatingLedger", SUP), Map.entry("basePortalContext", SUP),
            Map.entry("basePortalTasks", SUP), Map.entry("basePortalAttendanceBoard", SUP),
            Map.entry("basePortalSchedules", SUP), Map.entry("basePortalAttendanceMonthly", SUP),
            Map.entry("basePortalApprovalYield", SUP), Map.entry("basePortalApprovalTasks", SUP),
            Map.entry("basePortalInternalSettleRef", SUP), Map.entry("basePortalPerfLedger", SUP),
            Map.entry("basePortalYieldMonthly", SUP), Map.entry("basePortalEmployeeHome", SUP),
            Map.entry("basePortalDashboard", SUP), Map.entry("basePortalPerfRules", SUP),
            Map.entry("basePortalPayroll", SUP), Map.entry("basePortalExpenses", SUP),
            Map.entry("basePortalOperatingLedger", SUP), Map.entry("demand", SUP),
            Map.entry("demandDetail", SUP), Map.entry("demandStats", SUP),
            Map.entry("reconcileLedger", SUP), Map.entry("mySettleApplies", SUP),
            Map.entry("projectTabs", SUP), Map.entry("reconcileEntitySummary", SUP),
            Map.entry("reconcileExceptions", SUP), Map.entry("expenses", SUP),
            Map.entry("projectForecast", SUP), Map.entry("operatingOverview", SUP),
            Map.entry("operatingAnalysis", SUP), Map.entry("operatingSavedViews", SUP),
            Map.entry("settleCustomer", SUP), Map.entry("settleProjectSummary", SUP),
            Map.entry("settleBizSummary", SUP), Map.entry("settleCustomerMonths", SUP),
            Map.entry("settlePayableRows", SUP), Map.entry("reconInvoiceDiffs", SUP));
    /** ADR 0027: MINE_KEYS 已清空，保留引用以便与 PermissionScopeMatrixTest 同源 */
    private static final Set<String> MINE_KEYS = PermissionScopeMatrixTest.MINE_KEYS;
    private static final Set<String> MINE_DROP_KEYS = PermissionScopeMatrixTest.MINE_DROP_KEYS;
    private static final String MATRIX_NICKNAME = PermissionScopeMatrixTest.MATRIX_NICKNAME;
    private static Map<String, Object> sampleTables() {
        Map<String, Object> tables = new LinkedHashMap<>();
        for (String key : new PermissionPolicy().readAcl().keySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", "projects".equals(key) ? "P-矩阵" : key + "-1");
            row.put("amount", "100"); row.put("ap", "60");
            row.put("name", "客户甲公司"); row.put("short", "客甲"); row.put("code", "C" + Math.abs(key.hashCode()) % 1000);
            if ("projects".equals(key)) {
                row.put("pm", PermissionScopeMatrixTest.MATRIX_NICKNAME); row.put("members", List.of(PermissionScopeMatrixTest.MATRIX_NICKNAME));
            } else { row.put("proj", "P-矩阵"); }
            tables.put(key, List.of(row));
        }
        return Map.copyOf(tables);
    }
    static List<RoleView> allBases() {
        List<RoleView> out = new ArrayList<>();
        for (var base : SysadminConstants.BASES) {
            // supplier 行 sid 为空 (六组件签名) = 供应商身份链断: 全键整键不发 (2026-11-07 从严刀换格登记)
            String nickname = "supplier".equals(base.code()) ? "矩阵供应商" : MATRIX_NICKNAME;
            out.add(new RoleView(base.code(), base.code(), base.money(), base.scope(), List.of(), nickname));
        }
        return out;
    }
    @Test
    @DisplayName("格子数钉死: 281 读键 × 11 基线 = 3091 格")
    void cellCountPinned() {
        assertThat(policy.readAcl()).hasSize(281); // 265 + basePortal(+16)
        assertThat(SysadminConstants.BASES).hasSize(11);
        assertThat(allBases().size() * policy.readAcl().size()).isEqualTo(3091);
    }
    @Test
    @DisplayName("表级读 × 字段级 mask × 行级 scope: 10 基线 × 32 键逐格与批 2/4 登记表一致")
    void everyCellMatchesTheRegisteredExpectation() {
        List<String> diff = new ArrayList<>();
        int cells = 0;
        for (RoleView role : allBases()) {
            Map<String, Object> narrowed = NarrowForTests.narrow(narrower, SAMPLE_TABLES, role);
            for (Map.Entry<String, Object> entry : SAMPLE_TABLES.entrySet()) {
                cells++;
                String key = entry.getKey();
                Object expected = expectedCell(role, key);
                if (expected == DENIED) {
                    if (narrowed.containsKey(key)) {
                        diff.add(role.base() + " 读 " + key + ": 登记表判整键拦除, 实际却发了");
                    }
                    continue;
                }
                if (!narrowed.containsKey(key)) {
                    diff.add(role.base() + " 读 " + key + ": 登记表判可读, 实际整键不发");
                } else if (expected == PASS && narrowed.get(key) != SAMPLE_TABLES.get(key)) {
                    diff.add(role.base() + " 读 " + key + ": 登记表判原样透传, 实际行被改写");
                } else if (expected == MASKED && narrowed.get(key) == SAMPLE_TABLES.get(key)) {
                    diff.add(role.base() + " 读 " + key + ": 登记表判收窄重装, 实际行原样 (③④ 未生效)");
                }
            }
        }
        // 281 读键 × 11 基线 = 3091 (265 + basePortal 16 键)
        assertThat(cells).isEqualTo(3091);
        assertThat(diff).as("金矩阵有 " + diff.size() + " 格与登记表不一致").isEmpty(); }
    private static final Object PASS = new Object(), MASKED = new Object(), DENIED = new Object();
    private static Object expectedCell(RoleView role, String key) {
        // 供应商身份链断 (supplier 行 sid 为空): 无本档, 全键整键不发 (2026-11-07 从严刀换格登记, 见类注)
        if (PermissionConstants.BASE_SUPPLIER.equals(role.base())) {
            return DENIED;
        }
        List<String> denyBases = DENY_TABLE.get(key);
        if (denyBases != null && denyBases.contains(role.base())) {
            return DENIED;
        }
        if (MINE_KEYS.contains(key) && !"all".equals(role.scope())) {
            if (MINE_DROP_KEYS.contains(key)) {
                return DENIED;
            }
            return MASKED;
        }
        return PASS;
    }
    @Test
    @DisplayName("ADR 0027: ReadGate 不再按 employee/pm 基线整键拦除 customers/custMap，改由显式权限点控制")
    void employeeViewIsDeniedCustomerKeys() {
        RoleView employee = new RoleView("employee", "employee", false, "serverFiltered", List.of(), MATRIX_NICKNAME);
        Map<String, Object> narrowed = NarrowForTests.narrow(narrower, SAMPLE_TABLES, employee);
        assertThat(narrowed).containsKeys("customers", "custMap", "settleApplies", "reimbursements", "DICT");
    }
    @Test
    @DisplayName("词表抽钉: moneyExempt 逐键钉死, 改名即换格")
    void moneyVocabularyPinned() {
        assertThat(policy.moneyExempt()).containsExactlyInAnyOrder(
                "settleApplies", "settleBills", "reimbursements", "flowInsts");
    }
    @Test
    @DisplayName("ADR 0027 收缩契约: customers/custMap 仅拦 supplier，无非供应商 denyBases")
    void batchTwoCellsPinned() {
        assertThat(policy.readRule("customers").denyBases()).containsExactly("supplier");
        assertThat(policy.readRule("custMap").denyBases()).containsExactly("supplier");
    }
    @Test
    @DisplayName("ADR 0027: pm 视角 ReadGate 不再暗拦 customers/custMap，由显式页签权限点控制")
    void pmViewIsDeniedCustomerKeys() {
        RoleView pm = new RoleView("pm", "pm", false, "serverFiltered", List.of(), MATRIX_NICKNAME);
        Map<String, Object> narrowed = NarrowForTests.narrow(narrower, SAMPLE_TABLES, pm);
        assertThat(narrowed).containsKeys("customers", "custMap", "projects", "contracts");
    }
    @Test
    @DisplayName("写端点: 全格齐全 (批3 60 + 各线递增), WARN 清零, 会话/自助/不设闸链判 bases=[\"*\"]")
    void writeAclPinned() { var w = policy.writeAcl(); // 583 = 561 + basePortal(+17) + main(+5)
        assertThat(w).hasSize(583).containsKeys("/api/base/task/save", "/api/sysadmin/job-run", "/api/base/task/floor-qty", "/api/attendance/monthly/seal",
                "/api/base-operating/internal-settlement/line/save", "/api/base-operating/internal-settlement/line/delete",
                "/api/base-operating/expense/payment/add", "/api/base-operating/expense/follow-up", "/api/base-operating/expense/payable/void",
                "/api/attendance/simulate/punch", "/api/settle/bill-withdraw", "/api/payroll/archive/cell", "/api/work-report/settle/recalc",
                "/api/work-report/settle/confirm", "/api/work-report/settle/cancel-confirm", "/api/work-report/settle/adjust", "/api/wecom/broadcast",
                "/api/wecom/broadcast/result", "/api/wecom/groups", "/api/wecom/groups/refresh", "/api/kbfile/assign", "/api/attendance/group/card-points",
                "/api/settle/customer-save", "/api/settle/customer-cycle-save", "/api/kbfile/dir-add", "/api/kbfile/dir-rename", "/api/kbfile/dir-remove",
                "/api/kbfile/tree-file-add", "/api/kbfile/tree-file-remove", "/api/kbfile/dir-set-pwd", "/api/kbfile/dir-clear-pwd", "/api/kbfile/dir-unlock",
                "/api/aiKeys/create", "/api/aiKeys/revoke", "/api/ai/v1/customers/resolve", "/api/ai/v1/employees/resolve", "/api/ai/v1/projects/preview",
                "/api/system/demandDefaultHandlerSave", "/api/ai/v1/demands/preview", "/api/ai/v1/demands/submit", "/api/ai/v1/operating/confirm",
                "/api/project/detail-bases-save");
        assertThat(w.get("/api/attendance/group/card-points").points()).containsExactly("attendance.group.edit"); // V310 缩改复用组编辑点
        assertThat(w.get("/api/ocr/extract").points()).containsExactlyInAnyOrder("supplier.edit", "supplier.selfEdit"); // 两形态任一闸
        assertThat(w.get("/api/ar/invoice-ocr").points()).containsExactlyInAnyOrder("ar.entry", "ar.invoice"); // 发票 OCR 任一闸
        assertThat(w.get("/api/approval/form/apply").points()).isEmpty(); // 审批解耦刀: 指派即授权 (八端点 NO_GATE bases=["*"])
        assertThat(w.get("/api/sysadmin/user-data-scope").points()).containsExactly("sysadmin.datascope"); // B刀(V166)
        var pu = w.get("/api/push/unbind"); assertThat(pu.points()).isEmpty(); assertThat(pu.bases()).containsExactly("*"); // 自助链 NO_GATE
        assertThat(w.get("/api/sysadmin/role-field-acl").points()).containsExactly("system:role:field-acl"); // FA4 覆盖行保存点
        for (String a : List.of("job-update", "job-run")) assertThat(w.get("/api/sysadmin/" + a).points()).containsExactly("sysadmin.job");
        assertThat(w.get("/api/sysadmin/role-points").points()).containsExactly("role", "system:role:assign"); // 甲闸刀
        assertThat(w.get("/api/org/position/role").points()).containsExactly("org.position.role"); // 刀2 can 形
        for (String a : List.of("flow-add", "flow-exclude")) assertThat(w.get("/api/bank/" + a).points()).containsExactly("bank.import");
        for (String a : List.of("save", "remove")) assertThat(w.get("/api/coacct/" + a).points()).containsExactly("coacct.edit");
        assertThat(policy.warnings()).isEmpty(); assertThat(w.get("/api/auth/login").bases()).containsExactly("*");
        assertThat(w.get("/api/sysadmin/user-create").points()).containsExactly("system:user:create");
        for (var a : List.of("bill-paynote", "bill-export")) assertThat(w.get("/api/settle/" + a).points()).containsExactly("bill.note"); // L09 备注+导出
        var payActs = List.of("mark-result", "repay", "pay-register", "pay-reverse");
        for (var a : payActs) assertThat(w.get("/api/settle/bill-" + a).points()).containsExactly("settle.pay");
        assertThat(w.get("/api/settle/bill-void").points()).containsExactly("settle.finApprove"); assertThat(w).doesNotContainKey("/api/settle/permit-issue");
        assertThat(w.get("/api/settle/withdraw").points()).containsExactly("settle.apply");
        for (var a : List.of("create-batch", "withdraw-batch", "draft-delete")) assertThat(w.get("/api/settle/" + a).points()).containsExactly("settle.apply");
        var bg = w.get("/api/settle/bill-generate"); assertThat(bg.points()).containsExactly("bill.gen"); assertThat(bg.bases()).containsExactly("supplier");
        assertThat(w.get("/api/settle/bill-approve").points()).containsExactly("settle.finApprove"); // 门户单源 V74
        assertThat(w.get("/api/file/upload").points()).containsExactlyInAnyOrder("ar.entry", "bill.upload", "contract.edit",
                "demand.use", "inquiry.edit", "kbfile.upload", "personnel.employee.edit", "reim.apply", "supplier.selfEdit"); // 九点并集 V273/V383
        for (var k : List.of("save", "ledger-export")) assertThat(w.get("/api/asset/" + k).points()).containsExactly("asset.edit", "finance:assetEdit");
        for (String a : List.of("save", "tree-file-add")) assertThat(w.get("/api/kbfile/" + a).points()).containsExactly("kbfile.upload");
        var treeRm = w.get("/api/kbfile/tree-file-remove"); assertThat(treeRm.points()).isEmpty(); assertThat(treeRm.bases()).containsExactly("*");
    }
    @Test
    void masterDataDeletePointsPinned() {
        var w = policy.writeAcl();
        assertThat(w.get("/api/project/detail-bases-save").points()).containsExactly("project.price");
        assertThat(w.get("/api/base-operating/payroll/item/save").points()).containsExactly("baseoperating.payroll");
        assertThat(w.get("/api/base-operating/payroll/monthly/calculate").points()).containsExactly("baseoperating.payroll");
        for (var p : List.of("perf-rule/save", "perf-rule/delete", "perf-reconcile/export"))
            assertThat(w.get("/api/base-operating/payroll/" + p).points()).containsExactly("baseoperating.payroll");
        assertThat(w).containsKeys("/api/ai/v1/projects/batch-create", "/api/kbfile/assign/batch"); assertThat(policy.allPoints()).hasSize(154);
        for (var p : List.of("payment/add", "follow-up", "payable/void")) {
            assertThat(w.get("/api/base-operating/expense/" + p).points()).containsExactly("baseoperating.payment");
        }
        assertThat(w.get("/api/settle/delete").points()).containsExactly("settle.delete");
        assertThat(w.get("/api/work-report/whitelist/add").points()).containsExactly("report.whitelist");
        for (String k : List.of("/api/kbfile/dir-set-pwd", "/api/kbfile/dir-clear-pwd", "/api/kbfile/dir-unlock")) assertThat(w.get(k).points()).isEmpty();
        for (String k : List.of("/api/customer/delete-apply", "/api/project/delete-apply", "/api/supplier/delete-apply"))
            assertThat(w.get(k).points()).containsExactly(k.replace("/api/", "").replace("/delete-apply", ".delete"));
    }
    /** <b>批 3 换格登记</b>: 63 WARN 清零; <b>FX6/刀B</b> 调整后 NO_GATE 随新链统计. */
    @Test @DisplayName("批 3 上线格: 挂点点集逐域抽钉 (改挂点必须过登记)")
    void batchThreeCellsPinned() {
        var w = policy.writeAcl();
        assertThat(w.get("/api/settle/pass").points()).containsExactly(
                "settle.approve", "settle.bizApprove", "settle.confirm", "settle.finApprove");
        assertThat(w.get("/api/settle/reject").points()).containsExactly("settle.reject");
        assertThat(w.get("/api/project/advance").points()).containsExactly(
                "status.accept", "status.exec", "status.invoice", "status.paid", "status.recon");
        assertThat(w.get("/api/project/recycle").points()).containsExactly("status.recycle");
        assertThat(w.get("/api/supplier/change-submit").points()).containsExactly("supplier.selfEdit");
        assertThat(w.get("/api/supplier/save").points()).containsExactly("supplier.edit");
        assertThat(w.get("/api/system/dictSave").points()).containsExactly("dict");
        assertThat(w.get("/api/system/dictAppend").points()).containsExactly("dict", "dict.add");
        assertThat(w.get("/api/bank/writeoff").points()).containsExactly("flow.match");
        assertThat(w.get("/api/ar/manual-entry").points()).containsExactly("ar.entry");
        for (String arPath : List.of("invoice-update", "invoice-link", "invoice-unlink")) {
            assertThat(w.get("/api/ar/" + arPath).points()).containsExactly("ar.invoice");
        }
        assertThat(w.values().stream().filter(r -> r.points().isEmpty()).count()).isEqualTo(48);
        for (String path : List.of("/api/msg/read", "/api/msg/read-all", "/api/portal/entry/{token}", "/api/ai/v1/customers/resolve",
                "/api/ai/v1/employees/resolve", "/api/ai/v1/projects/preview", "/api/ai/v1/projects/batch-create",
                "/api/ai/v1/demands/preview", "/api/ai/v1/demands/submit", "/api/ai/v1/operating/confirm")) {
            assertThat(policy.writeAcl().get(path).bases()).containsExactly("*"); assertThat(policy.writeAcl().get(path).points()).isEmpty();
        }
        for (String a : List.of("template-save", "template-restore")) {
            assertThat(policy.writeAcl().get("/api/msg/" + a).points()).containsExactly("system:msgtemplate:update");
            assertThat(policy.writeAcl().get("/api/msg/" + a).bases()).containsExactly("admin");
        }
    }
    @Test
    void baseOperatingPayrollBatchPointsPinned() {
        var w = policy.writeAcl();
        for (var p : List.of("monthly/cancel-confirm", "slip-batch/create", "slip-batch/send", "slip-batch/delete",
                "slip-feedback/handle", "pay-batch/create", "pay-batch/delete"))
            assertThat(w.get("/api/base-operating/payroll/" + p).points()).containsExactly("baseoperating.payroll");
        assertThat(w.get("/api/base-operating/payroll/pay-batch/export-bank").points())
                .containsExactlyInAnyOrder("baseoperating.payroll", "baseoperating.payconfirm");
        assertThat(w.get("/api/base-operating/payroll/pay-batch/confirm-pay").points()).containsExactly("baseoperating.payconfirm");
        assertThat(w.get("/api/base-operating/adjustment/create").points()).containsExactly("baseoperating.expense");
        assertThat(w.get("/api/base-operating/ledger/export").points()).containsExactly("baseoperating.view"); } }
