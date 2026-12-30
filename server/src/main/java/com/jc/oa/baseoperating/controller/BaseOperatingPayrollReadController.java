package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollArchiveGridResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollArchiveResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollArchivesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollAttGroupOptionsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollGroupOptionsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollGroupResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollItemsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollMonthliesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollMonthlyEditLogResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollMonthlyGridResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollMonthlyResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollMonthlyStatsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollOpLogsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollPerfRuleLogsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollPerfRulesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollPerfSnapshotResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollTemplateOptionsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollTemplateResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollTemplatesResult;
import com.jc.oa.baseoperating.service.BaseOperatingPayrollQueryService;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.service.PayrollArchiveGridQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地经营-基地薪酬读端点 (ticket 07):
 * 独立路由 /api/base-operating/payroll/**, 经 ReadGate 过闸 + baseoperating.payroll + 单基地访问范围校验。
 */
@Tag(name = "基地经营-基地薪酬读", description = "基地薪资项 / 模板 / 薪资设置 / 个人定薪 / 月度算薪与日志")
@RestController
@RequestMapping("/api/base-operating/payroll")
@RequiredArgsConstructor
public class BaseOperatingPayrollReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseOperatingPayrollQueryService query;

    @GetMapping("/items")
    @Operation(summary = "基地薪资项目列表")
    public ApiResult<BaseOperatingPayrollItemsResult> items(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_ITEMS,
                query.items(baseId, q), roles.current(), BaseOperatingPayrollItemsResult::new));
    }

    @GetMapping("/templates")
    @Operation(summary = "基地计薪模板分页")
    public ApiResult<BaseOperatingPayrollTemplatesResult> templates(
            @RequestParam(required = false) Long baseId,
            PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_TEMPLATES,
                query.templates(baseId, q, page, size),
                roles.current(), BaseOperatingPayrollTemplatesResult::new));
    }

    @GetMapping("/templates/options")
    @Operation(summary = "基地计薪模板候选")
    public ApiResult<BaseOperatingPayrollTemplateOptionsResult> templateOptions(
            @RequestParam(required = false) Long baseId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_TEMPLATE_OPTIONS,
                query.templateOptions(baseId),
                roles.current(), BaseOperatingPayrollTemplateOptionsResult::new));
    }

    @GetMapping("/template")
    @Operation(summary = "基地计薪模板详情")
    public ApiResult<BaseOperatingPayrollTemplateResult> template(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_TEMPLATE,
                query.templateDetail(baseId, id),
                roles.current(), BaseOperatingPayrollTemplateResult::new));
    }

    @GetMapping("/groups/options")
    @Operation(summary = "基地已配薪资考勤组候选")
    public ApiResult<BaseOperatingPayrollGroupOptionsResult> groupOptions(
            @RequestParam(required = false) Long baseId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_GROUP_OPTIONS,
                query.groupOptions(baseId),
                roles.current(), BaseOperatingPayrollGroupOptionsResult::new));
    }

    @GetMapping("/att-groups/options")
    @Operation(summary = "基地纯净考勤组候选")
    public ApiResult<BaseOperatingPayrollAttGroupOptionsResult> attGroupOptions(
            @RequestParam(required = false) Long baseId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_ATT_GROUP_OPTIONS,
                query.attGroupOptions(baseId),
                roles.current(), BaseOperatingPayrollAttGroupOptionsResult::new));
    }

    @GetMapping("/group")
    @Operation(summary = "基地薪资配置详情")
    public ApiResult<BaseOperatingPayrollGroupResult> group(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String id,
            @RequestParam(required = false) String attendanceGroupId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_GROUP,
                query.groupDetail(baseId, id, attendanceGroupId),
                roles.current(), BaseOperatingPayrollGroupResult::new));
    }

    @GetMapping("/archives")
    @Operation(summary = "基地按花名册个人定薪分页")
    public ApiResult<BaseOperatingPayrollArchivesResult> archives(
            @RequestParam(required = false) Long baseId,
            PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_ARCHIVES,
                query.archives(baseId, q, page, size),
                roles.current(), BaseOperatingPayrollArchivesResult::new));
    }

    @GetMapping("/archive-grid")
    @Operation(summary = "基地个人定薪基准值表格")
    public ApiResult<BaseOperatingPayrollArchiveGridResult> archiveGrid(
            @RequestParam(required = false) Long baseId,
            PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        PayrollArchiveGridQueryService.GridPage data = query.archiveGrid(baseId, q.groupId(),
                intOrNull(q.year()), intOrNull(q.month()), q, page, size);
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_ARCHIVE_GRID,
                data.rows(), roles.current(),
                (r, h) -> new BaseOperatingPayrollArchiveGridResult(
                        r, h, data.columns(), data.monthLocked(), data.csvText())));
    }

    @GetMapping("/archive")
    @Operation(summary = "基地单员工定薪版本详情")
    public ApiResult<BaseOperatingPayrollArchiveResult> archive(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String employeeId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_ARCHIVE,
                query.archiveDetail(baseId, employeeId),
                roles.current(), BaseOperatingPayrollArchiveResult::new));
    }

    @GetMapping("/monthlies")
    @Operation(summary = "基地月度计薪单分页")
    public ApiResult<BaseOperatingPayrollMonthliesResult> monthlies(
            @RequestParam(required = false) Long baseId,
            PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLIES,
                query.monthlies(baseId, q, page, size),
                roles.current(), BaseOperatingPayrollMonthliesResult::new));
    }

    @GetMapping("/monthlies/periods")
    @Operation(summary = "基地月度计薪有单期间")
    public ApiResult<BaseOperatingPayrollMonthliesResult> monthlyPeriods(
            @RequestParam(required = false) Long baseId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLIES,
                query.monthlyPeriods(baseId),
                roles.current(), BaseOperatingPayrollMonthliesResult::new));
    }

    @GetMapping("/monthly")
    @Operation(summary = "基地单人计薪单详情")
    public ApiResult<BaseOperatingPayrollMonthlyResult> monthly(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLY,
                query.monthlyDetail(baseId, id),
                roles.current(), BaseOperatingPayrollMonthlyResult::new));
    }

    @GetMapping("/monthly-grid")
    @Operation(summary = "基地月度计薪整表网格")
    public ApiResult<BaseOperatingPayrollMonthlyGridResult> monthlyGrid(
            @RequestParam(required = false) Long baseId,
            PayrollTableQueryParams q) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLY_GRID,
                query.monthlyGrid(baseId, q.groupId(), intOrNull(q.year()), intOrNull(q.month()), q),
                roles.current(), BaseOperatingPayrollMonthlyGridResult::new));
    }

    @GetMapping("/monthly-edit-log")
    @Operation(summary = "基地月度计薪行级留痕")
    public ApiResult<BaseOperatingPayrollMonthlyEditLogResult> monthlyEditLog(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String monthlyId,
            @RequestParam(required = false) String itemId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLY_EDIT_LOG,
                query.monthlyEditLogs(baseId, monthlyId, itemId),
                roles.current(), BaseOperatingPayrollMonthlyEditLogResult::new));
    }

    @GetMapping("/monthly-statistics")
    @Operation(summary = "基地月表统计头")
    public ApiResult<BaseOperatingPayrollMonthlyStatsResult> monthlyStatistics(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLY_STATS,
                query.monthlyStats(baseId, groupId, intOrNull(year), intOrNull(month)),
                roles.current(), BaseOperatingPayrollMonthlyStatsResult::new));
    }

    @GetMapping("/op-logs")
    @Operation(summary = "基地薪酬操作日志")
    public ApiResult<BaseOperatingPayrollOpLogsResult> opLogs(
            @RequestParam(required = false) Long baseId,
            PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_OP_LOGS,
                query.opLogs(baseId, q, page, size),
                roles.current(), BaseOperatingPayrollOpLogsResult::new));
    }

    @GetMapping("/perf-rules")
    @Operation(summary = "基地项目绩效规则列表")
    public ApiResult<BaseOperatingPayrollPerfRulesResult> perfRules(
            @RequestParam(required = false) Long baseId,
            PayrollTableQueryParams q) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_PERF_RULES,
                query.perfRules(baseId, q),
                roles.current(), BaseOperatingPayrollPerfRulesResult::new));
    }

    @GetMapping("/perf-rule-logs")
    @Operation(summary = "基地项目绩效规则变更日志")
    public ApiResult<BaseOperatingPayrollPerfRuleLogsResult> perfRuleLogs(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String pricingDetailId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_PERF_RULE_LOGS,
                query.perfRuleLogs(baseId, pricingDetailId),
                roles.current(), BaseOperatingPayrollPerfRuleLogsResult::new));
    }

    @GetMapping("/perf-snapshot")
    @Operation(summary = "基地项目绩效计算依据与封账对账快照")
    public ApiResult<BaseOperatingPayrollPerfSnapshotResult> perfSnapshot(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_PERF_SNAPSHOT,
                query.perfSnapshot(baseId, groupId, intOrNull(year), intOrNull(month)),
                roles.current(), BaseOperatingPayrollPerfSnapshotResult::new));
    }

    private static Integer intOrNull(String raw) {
        Long v = OrgIdUtils.parseOrNull(raw);
        return v == null ? null : v.intValue();
    }
}
