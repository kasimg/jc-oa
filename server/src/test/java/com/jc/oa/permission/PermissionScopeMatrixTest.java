package com.jc.oa.permission;

import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 批 4 行级格 (角色 × 代表行 × 可见性, 设计稿 §9 批 4 验收) —— 真词表 policy 下逐格断言行裁。
 * <p>批 4 换格登记: 与生成器 MINE_KEYS 同步; 改名单必须过本类登记。</p>
 */
@Tag("data-safety") class PermissionScopeMatrixTest {
    /** scope=mine 的键 (批 4 登记表, 与生成器 MINE_KEYS 同步; settlePermits 删; finCashExpense/行带 proj) */
    static final Set<String> MINE_KEYS = Set.of(
            "projects", "contracts", "settleApplies", "reimbursements", "receivables", "invoices",
            "costs", "settleBills", "urgeLogs", "finCashExpense", "bizTimeline", "settlePayableRows", "receipts",
            "reconInvoiceDiffs", "reconcileLedger", "reconcileExceptions", "pricingHistory", "expenses", "projectForecast",
            "operatingOverview");
    /** 跨 PM 聚合键: mine 角色整键不发 (现只剩 urgeLogs) */
    static final Set<String> MINE_DROP_KEYS = Set.of("urgeLogs");
    /** 样例行 pm/members 显示名 (金矩阵同款) */
    static final String MATRIX_NICKNAME = "矩阵操作员";
    private final PermissionPolicy policy = new PermissionPolicy();
    private final BootstrapNarrower narrower = new BootstrapNarrower(policy);
    @Test
    @DisplayName("批 4 行级格: mine 裁行 / self 同谓词裁空 / 供应商身份链断整键不发 / DROP 整键不发 / all 原样 / 词表外不裁")
    void scopeRowMatrixPinned() {
        Map<String, Object> tables = representativeRows();
        // pm (赵一凡, mine; 2026-12-17 数据域页签权限刀换格): 只认负责人组 pm/pms → P1 命中, P4 (只 members) 不命中; P2 不命中, P3 脏串不做子串
        Map<String, Object> pm = NarrowForTests.narrow(narrower, tables, new RoleView("pm", "pm", false, "mine", List.of(), "赵一凡"));
        assertThat(idsOf(pm, "projects")).containsExactly("P1");
        assertThat(idsOf(pm, "settleApplies")).containsExactly("SA1");
        // settleBills 2026-12-17 移出 MINE_DROP: 改按项目并集裁行 (P1 可见 → 只剩 B1)
        assertThat(idsOf(pm, "settleBills")).containsExactly("B1");
        assertThat(idsOf(pm, "suppliers")).containsExactly("S1");

        // employee (赵一凡, mine): 保持四组 → P1 (pm) / P4 (members JSON 串) 均命中, 连带同判
        Map<String, Object> employee = NarrowForTests.narrow(narrower, tables,
                new RoleView("employee", "employee", false, "mine", List.of(), "赵一凡"));
        assertThat(idsOf(employee, "projects")).containsExactly("P1", "P4");
        assertThat(idsOf(employee, "settleApplies")).containsExactly("SA1");
        assertThat(idsOf(employee, "settleBills")).containsExactly("B1", "B4");

        // 无角色会话 (RoleViewService NO_ROLE: base 落 employee, scope=self, 昵称空串): 同谓词裁空, 聚合键不发
        Map<String, Object> noRole = NarrowForTests.narrow(narrower, tables,
                new RoleView("", "employee", false, "self", List.of(), ""));
        assertThat((List<?>) noRole.get("projects")).isEmpty();
        assertThat((List<?>) noRole.get("settleApplies")).isEmpty();
        assertThat((List<?>) noRole.get("settleBills")).isEmpty();
        assertThat(noRole).doesNotContainKey("urgeLogs");

        // supplier 基线 sid=null (身份链断): 整键不发 —— 换格登记 (2026-11-07 从严刀: 落内部视图改为全键不发)
        Map<String, Object> supplier = NarrowForTests.narrow(narrower, tables,
                new RoleView("supplier", "supplier", false, "self", List.of(), "赵大客户"));
        assertThat(supplier).isEmpty();
        // admin (all): 原样透传, 一行不少
        Map<String, Object> admin = NarrowForTests.narrow(narrower, tables,
                new RoleView("admin", "admin", true, "all", List.of(), "管理员"));
        assertThat(idsOf(admin, "projects")).containsExactly("P1", "P2", "P3", "P4");
        assertThat(idsOf(admin, "settleApplies")).containsExactly("SA1", "SA2", "SA3", "SA4");
        assertThat(idsOf(admin, "settleBills")).containsExactly("B1", "B2", "B3", "B4");
    }

    @Test
    @DisplayName("supplier 会话 (sid): self 白名单不含 urgeLogs/approval* 读键 (2026-12-22 收口), 白名单键照旧")
    void supplierSidWhitelistOmitsUrgeLogsAndApprovalKeys() {
        Map<String, Object> tables = new LinkedHashMap<>();
        tables.put("urgeLogs", List.of(Map.of("id", "U1", "pm", "S-9101")));
        tables.put("approvalCandidates", List.of(Map.of("id", "A1")));
        tables.put("settleApplies", List.of(Map.of("id", "SA1", "sup", "S-9101")));
        Map<String, Object> narrowed = NarrowForTests.narrow(narrower, tables,
                new RoleView("", "employee", false, "self", List.of(), "", "S-9101"));
        assertThat(narrowed).containsOnlyKeys("settleApplies");
        assertThat(ScopeRules.SELF_PASS_KEYS).doesNotContain("urgeLogs");
    }

    /**
     * 读键全集登记表 (157 = 骨架 33 + hros 复刻域 78, 2026-10-22 存量债刀按 policy 实测入册;
     * 组织骨架刀 C1 补 orgOrgTypes, 3b 段1 补 orgJobChannels 职级通道键, 段2 补 orgJobPositions
     * 职务键, 段3 补 orgEmployeeLabels 员工标签键, 段4 补 orgWorkAreas/orgWorkPlaces 工作区域/地点键,
     * 4a-1 补 orgChart 架构图键, 4a-2 补 orgSwitch 租户开关与 orgScope 数据范围键;
     * 合同族 8b 补 7 键; 2026-10-23 编制业务下线摘 orgDepartmentJobManning/orgHeadcounts 两键;
     * 2026-10-26 hros 并入补登记 41 键; 委托授权刀 2026-10-27 曾补 teamMembers/teamAssignableRoles
     * 两键 (serverFiltered), 随团队管理退役 2026-11-04 摘出登记)。
     * 换键走登记制: 增删读键必须同步这里并写明来源; 注释保留了骨架键的上线线出处。
     */
    private static final String[] READ_KEY_REGISTER = {
            "receivables", "invoices", "receipts", "reconInvoiceDiffs", "custMap", "customers", "contracts", "costs",
            "bankAccounts", "bankFlows", "bankRules", "bankBatches", "flowTypes", "flowInsts",
            "messages", "projects", "reimbursements", "settleApplies",
            "settleBills", "urgeLogs", "suppliers", "DICT", "channels",
            // 结算记录按发起人隔离刀 (2026-12-14): 我发起的/待我处理读键 (scope=serverFiltered /
            // denyBases=[supplier]; mine=发起人 id 优先 / pending=链上资格在 SettleMyQueryService 内做)
            "mySettleApplies",
            // 数据域页签权限刀 (2026-12-17): 项目页签五签读键 (scope=serverFiltered / denyBases=[supplier];
            // 行裁与点闸在 ProjectQueryService 内做; 旧结算月报读键 ticket 06 下线)
            "projectTabs",
            // 客户结算与商务视角聚合刀 (2026-12-18): 三键 scope=serverFiltered / denyBases=[supplier];
            // 业务闸 requireBizViewer 与聚合分组在 SettleCustomer* 服务内做
            "settleCustomer", "settleProjectSummary", "settleBizSummary", "settleCustomerMonths", // 客户对账改版 2026-12-22
            "bizTimeline", // 统一业务时间线 (ticket 02): scope=mine 项目并集裁行 + 供应商 self 白名单; 服务内再裁客户敏感侧
            "settlePayableRows", "settleSupplierBalances", // ticket 06 项目×月/供应商余额
            "reconcileLedger", "reconcileEntitySummary", "reconcileExceptions", "expenses", // ticket 05 费用
            "projectForecast", "operatingOverview", "operatingAnalysis", "operatingSavedViews", // 07/08/09
            // L04 系统配置 + L05 支出分类 + L07 公司账户: 五键均 scope=all / 无 mask (配置类小键;
            // coAccounts D3②b 起 readRoles=[finance,admin,三总监], 其余四键人人可读)
            "config", "expTree", "expMap", "costHook", "coAccounts",
            // CT1 字典类型目录 (code+name, 与 DICT 同档 scope=all / 无 mask)
            "dictTypes", "pricingConfig", "assetItems", "assetLogs", "assetWarn", "assetRepairs", "assetSelf",
            "assetDeptScope", "kbfiles", "kbfiletree", "kbfileAssignOptions",
            // ---- hros 复刻域 81 键 (全部 scope=all) ----
            "orgChart", "orgDepartments", "orgEmployeeLabels", "orgJobCategories", "orgJobChannels", "orgJobLevels",
            "orgJobPositions", "orgOrgTypes", "orgPositionOptions", "orgPositions", "orgScope", "orgSwitch",
            "orgWorkAreas", "orgWorkPlaces",
            "personnelEmployee", "personnelEmployeeStats", "personnelEmployees", "personnelCareers",
            "personnelEntrySignFields", "personnelEntrySubmission", "personnelHistory", "personnelIntents",
            "personnelLeaveReasons", "personnelOnLeave", "personnelProbations", "personnelRecycle",
            "personnelTransfers", "personnelTransferLedger", "personnelProbationStats", "personnelDepartureStats",
            "personnelContractCompanies", "personnelContractNeedTerminate", "personnelContractNotSigned",
            "personnelContractRecords", "personnelContractStats", "personnelContractTypes", "personnelContracts",
            "approvalDetail", "approvalHandled", "approvalMine", "approvalTodo", "approvalCandidates",
            "approvalFlowDef", "approvalCustomType", "approvalProjectCandidates", "approvalCoAccountCandidates",
            "approvalBaseCandidates",
            // 审批时间三段式与补卡刀③ (2026-11-25): 补卡月度用量读面 (登录即可读, used/limit 两键)
            "approvalPatchCardUsage",
            // 考勤 attendance (13)
            "attendanceCardPointOptions", "attendanceCardWifiOptions", "attendanceGroupOptions",
            "attendanceShiftOptions",
            "attendanceDailies", "attendanceDaily", "attendanceGroup", "attendanceGroups",
            "attendanceLeaveBalances", "attendanceMonthlies", "attendanceMonthly",
            "attendanceMonthlyConfirms", "attendancePunches", "attendanceSelf",
            "attendanceSelfCalendar", "attendanceSelfLeaveBalance", "attendanceSelfLeaveEstimate", "attendanceSelfMonthly",
            // App 打卡刀 (2026-10-29): 自助打卡总览键 (scope=all; 行恒「自己」由服务端身份闸裁, 登录即可读)
            "checkinSelf",
            // 招聘 recruitment (13)
            "recruitmentCandidate", "recruitmentCandidateInterviews", "recruitmentCandidateOffers",
            "recruitmentCandidateOptions", "recruitmentCandidates", "recruitmentChannels",
            "recruitmentFunnel", "recruitmentInterviews", "recruitmentJob",
            "recruitmentJobOptions", "recruitmentJobs",
            "recruitmentOffer", "recruitmentOffers", "recruitmentTalentpool", "recruitmentTalentpools",
            // 薪酬 payroll (9; payrollGroups 随 V291 合组刀 /groups 分页端点下线出集)
            "payrollGroup", "payrollGroupOfEmployee", "payrollGroupOptions",
            "payrollItems",
            "payrollMembers", "payrollMonthlies", "payrollMonthly", "payrollSelfMonthly",
            "payrollTemplate", "payrollTemplateOptions", "payrollTemplates",
            // 仪表盘 dashboard (1; 工作台汇总卡端点 2026-11-15 退役)
            "dashboardPersonnelStats",
            // 电子合同 / 社保 / 行政资产台账桩 (3)
            "econtracts", "socialRecords", "adminAssets",
            // ---- hros 并入补登记 (2026-10-26): V150~V159 薪酬十刀 + V144~V148 考勤树新增 41 键, 全 scope=all ----
            "approvalRoutes", "attendanceCardPoints", "attendanceCardWifis", "attendanceHolidays",
            "attendanceLeaveBalanceLogs", "attendanceLeaveSchemas", "attendanceLeaveTypes",
            "attendanceScheduleLeaves", "attendanceSchedulePlans", "attendanceSchedules",
            "attendanceShifts", "attendanceSpecialDays",
            "payrollArchive", "payrollArchives", "payrollArchiveGrid",
            "payrollMonthlyStats", "payrollOpLogs", "payrollPayBatch", "payrollPayBatches",
            "payrollReportDept",
            "payrollReportMonthly", "payrollReportStats", "payrollReportTax", "payrollSelfSlips",
            "payrollSettlements", "payrollSlipBatch", "payrollSlipBatches",
            "payrollSlipFeedbacks", "payrollSlipStats",
            // 任务中心刀 (2026-10-30): 任务行集读键 (scope=all / denyBases=[supplier]; 收到/发起/全部
            // 三页签的当事人闸在服务端 TaskQueryService 内做, 闸不裁行)
            "task",
            // 工作汇报刀 (V203, 2026-11-03): 汇报行集读键 (scope=all / denyBases=[supplier];
            // mine/received/today 页面的当事人闸在 WorkReportQueryService 内做, 闸不裁行)
            "report",
            // 日报结算刀 (V287, 2026-11-30): 月结算视图读键 (scope=all; 查看点闸在 ReportSettleValidator,
            // 闸不裁行; 供应商/无点角色由服务闸 REPORT-1019 拒, 旧 stats 已下线)
            "reportSettle",
            // 基地开支统计刀 (V219, 2026-11-06): 五键 (scope=all / denyBases=[supplier];
            // 基地/任务行级裁走 OrgDataScopeService 域内闸 (visibleDeptIdsOrNull), 闸不重复裁;
            // baseReport 随 D0 开支报表退役 2026-11-10 出清单)
            "baseInfo", "baseTask", "baseTaskView", "baseTaskDaily", "baseTaskSettle",
            // 填报总览/点结对账刀 (V238, 2026-11-12): 两键 (scope=all / denyBases=[supplier];
            // 权限 = 任务 leader 闸 requireTaskLeader 在 service, 闸不裁行)
            "baseFillOverview", "baseSettleRecon",
            // 单格修改历史 (V239, 2026-11-12): ▲浮层懒加载键 (scope=all / denyBases=[supplier]; leader 闸同上)
            "baseTaskDailyLog",
            // 月结事前预警 (V239, 2026-11-12): SAL-1120/1113 同款查询读键 (登录即可读; 行集随组模板裁)
            "payrollSettleWarn",
            // 看板后台化刀 (2026-11-07): 实付支出聚合键 (scope=mine, 行带 proj 走 RowProjView 连带裁;
            // 两腿=流水核销/无单据补认 + 核销合计行, 消费承接 D3②b 的看板/归集两面)
            "finCashExpense",
            // 薪资整表网格刀 (C-2, 2026-11-12; 收工漏钉随刀E并集补账): 月度单网格读键 + 行级编辑留痕
            "payrollMonthlyGrid", "payrollMonthlyEditLog",
            // 考勤日级调整刀 (刀E, 2026-11-12): 人×日矩阵 + ▲调整留痕 (scope=all / denyBases=[supplier];
            // 行级裁走 OrgDataScopeService visibleEmployeeIdsOrNull 同 /schedules 口径, 闸不重复裁)
            "attendanceMatrix", "attendanceDailyAdjustLogs",
            // 需求管理刀 (V273/V274, 2026-11-19 切片2/切片5 读端点): 三键 (scope=serverFiltered / denyBases=[supplier];
            // mine=submitter / assigned=handler / all 与详情当事人闸在 DemandQueryService 内做, 收窄链不裁行)
            "demand", "demandDetail", "demandStats",
            "inquiries", "pricingHistory",
            "baseOperatingBases", "baseOperatingRoster", "baseOperatingUserScope", // ticket 01
            "baseOperatingAttGroups", "baseOperatingAttGroup", "baseOperatingAttShifts", "baseOperatingAttSchedules",
            "baseOperatingAttScheduleLeaves", "baseOperatingAttSchedulePlans", "baseOperatingAttMatrix",
            "baseOperatingAttDailyAdjustLogs", "baseOperatingAttMonthlies", "baseOperatingAttMonthly", // ticket 02
            "baseOperatingExpenseCategories", "baseOperatingExpenses", "baseOperatingExpenseDetail", // ticket 10
            "baseOperatingExpenseApTodo", // ticket 11
            "baseOperatingTasks", "baseOperatingTaskOptions", "baseOperatingTaskDetail",
            "baseOperatingTaskRecon", "baseOperatingTaskDailyLogs", // ticket 04
            "baseOperatingSelfTasks", "baseOperatingSelfTaskDailyLogs", // ADR-0017
            "baseOperatingInternalSettlements", "baseOperatingInternalSettleOptions",
            "baseOperatingInternalSettleDetail", "baseOperatingInternalSettleLogs", // ticket 05
            "baseOperatingPayrollItems", "baseOperatingPayrollTemplates", "baseOperatingPayrollTemplateOptions",
            "baseOperatingPayrollTemplate", "baseOperatingPayrollGroupOptions", "baseOperatingPayrollAttGroupOptions",
            "baseOperatingPayrollGroup", "baseOperatingPayrollArchives", "baseOperatingPayrollArchiveGrid",
            "baseOperatingPayrollArchive", "baseOperatingPayrollMonthlies", "baseOperatingPayrollMonthly",
            "baseOperatingPayrollMonthlyGrid", "baseOperatingPayrollMonthlyEditLog",
            "baseOperatingPayrollMonthlyStats", "baseOperatingPayrollOpLogs", // ticket 07
            "baseOperatingPayrollPerfRules", "baseOperatingPayrollPerfRuleLogs",
            "baseOperatingPayrollPerfSnapshot", // ticket 08
            "baseOperatingPayrollSlipBatches", "baseOperatingPayrollSlipBatch",
            "baseOperatingPayrollSlipCandidates", "baseOperatingPayrollSlipFeedbacks",
            "baseOperatingPayrollSlipStats", "baseOperatingPayrollPayBatches",
            "baseOperatingPayrollPayBatch", "baseOperatingPayrollPayCandidates", // ticket 09
            "baseOperatingAdjustments", "baseOperatingLedger" // ticket 12
    };

    /** 服务端已过滤读键 (闸不再裁行) */
    static final Set<String> SERVER_FILTERED_KEYS = Set.of("messages", "demand", "demandDetail", "demandStats",
            "mySettleApplies", "projectTabs", "settleCustomer", "settleProjectSummary", "settleBizSummary",
            "settleCustomerMonths", "settleSupplierBalances", "reconcileEntitySummary", "operatingAnalysis",
            "operatingSavedViews", "baseOperatingBases", "baseOperatingRoster", "baseOperatingUserScope",
            "baseOperatingAttGroups", "baseOperatingAttGroup", "baseOperatingAttShifts", "baseOperatingAttSchedules",
            "baseOperatingAttScheduleLeaves", "baseOperatingAttSchedulePlans", "baseOperatingAttMatrix",
            "baseOperatingAttDailyAdjustLogs", "baseOperatingAttMonthlies", "baseOperatingAttMonthly",
            "baseOperatingExpenseCategories", "baseOperatingExpenses", "baseOperatingExpenseDetail",
            "baseOperatingExpenseApTodo", "baseOperatingTasks", "baseOperatingTaskOptions",
            "baseOperatingTaskDetail", "baseOperatingTaskRecon", "baseOperatingTaskDailyLogs",
            "baseOperatingSelfTasks", "baseOperatingSelfTaskDailyLogs",
            "baseOperatingInternalSettlements", "baseOperatingInternalSettleOptions",
            "baseOperatingInternalSettleDetail", "baseOperatingInternalSettleLogs",
            "baseOperatingPayrollItems", "baseOperatingPayrollTemplates", "baseOperatingPayrollTemplateOptions",
            "baseOperatingPayrollTemplate", "baseOperatingPayrollGroupOptions", "baseOperatingPayrollAttGroupOptions",
            "baseOperatingPayrollGroup", "baseOperatingPayrollArchives", "baseOperatingPayrollArchiveGrid",
            "baseOperatingPayrollArchive", "baseOperatingPayrollMonthlies", "baseOperatingPayrollMonthly",
            "baseOperatingPayrollMonthlyGrid", "baseOperatingPayrollMonthlyEditLog",
            "baseOperatingPayrollMonthlyStats", "baseOperatingPayrollOpLogs",
            "baseOperatingPayrollPerfRules", "baseOperatingPayrollPerfRuleLogs",
            "baseOperatingPayrollPerfSnapshot",
            "baseOperatingPayrollSlipBatches", "baseOperatingPayrollSlipBatch",
            "baseOperatingPayrollSlipCandidates", "baseOperatingPayrollSlipFeedbacks",
            "baseOperatingPayrollSlipStats", "baseOperatingPayrollPayBatches",
            "baseOperatingPayrollPayBatch", "baseOperatingPayrollPayCandidates",
            "baseOperatingAdjustments", "baseOperatingLedger");

    @Test
    @DisplayName("policy 词表与登记表一致: 全量读键 + scope=mine/serverFiltered/all 对齐")
    void policyMineKeysMatchTheRegister() {
        assertThat(policy.readAcl()).containsOnlyKeys(READ_KEY_REGISTER);
        policy.readAcl().forEach((key, rule) -> {
            String expected = SERVER_FILTERED_KEYS.contains(key) ? "serverFiltered"
                    : MINE_KEYS.contains(key) ? "mine" : "all";
            assertThat(rule.scope()).as("读键 " + key + " 的 scope").isEqualTo(expected);
        });
        assertThat(ScopeRules.MINE_DROP_KEYS).containsExactly("urgeLogs");
    }

    /**
     * 代表行: P1=赵一凡 (pm+members 双命中), P2=沈枭雄+孙晓/周敏, P3=脏 pm 连串 (memberHas
     * 不做子串匹配), P4=members JSON 串载体; 衍生键含 proj 命中/不命中/空串/缺键四格。
     */
    private static Map<String, Object> representativeRows() {
        Map<String, Object> tables = new LinkedHashMap<>();
        tables.put("projects", List.of(
                Map.of("id", "P1", "pm", "赵一凡", "members", List.of("赵一凡")),
                Map.of("id", "P2", "pm", "沈枭雄", "members", List.of("孙晓", "周敏")),
                Map.of("id", "P3", "pm", "沈枭雄白慧娟", "members", "脏串"),
                Map.of("id", "P4", "pm", "沈枭雄", "members", "[\"赵一凡\"]")));
        tables.put("settleApplies", List.of(
                Map.of("id", "SA1", "proj", "P1"),
                Map.of("id", "SA2", "proj", "P2"),
                Map.of("id", "SA3", "proj", ""),
                Map.of("id", "SA4")));
        tables.put("settleBills", List.of(
                Map.of("id", "B1", "proj", "P1"), Map.of("id", "B2", "proj", "P2"),
                Map.of("id", "B3", "proj", ""), Map.of("id", "B4", "proj", "P4")));
        tables.put("suppliers", List.of(Map.of("id", "S1")));
        return tables;
    }

    @SuppressWarnings("unchecked")
    private static List<String> idsOf(Map<String, Object> tables, String key) {
        return ((List<Map<String, Object>>) tables.get(key)).stream()
                .map(r -> String.valueOf(r.get("id"))).toList();
    }
}
