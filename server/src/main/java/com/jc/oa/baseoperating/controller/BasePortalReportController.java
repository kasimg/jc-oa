package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BasePortalDashboardResult;
import com.jc.oa.baseoperating.dto.BasePortalEmployeeHomeResult;
import com.jc.oa.baseoperating.dto.BasePortalPerfLedgerResult;
import com.jc.oa.baseoperating.dto.BasePortalYieldMonthlyResult;
import com.jc.oa.baseoperating.service.BasePortalReportService;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地门户 05 号工单只读统计控制器：
 * - GET /api/base-portal/perf-ledger
 * - GET /api/base-portal/yield-monthly
 * - GET /api/base-portal/employee-home
 * - GET /api/base-portal/dashboard
 */
@Tag(name = "基地门户-台账月报与双视角看板", description = "产量与绩效台账、完成量月报、员工主页与基地看板（强制基地隔离与隐私裁剪）")
@RestController
@RequestMapping("/api/base-portal")
@RequiredArgsConstructor
public class BasePortalReportController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BasePortalReportService reportService;

    @GetMapping("/perf-ledger")
    @Operation(summary = "产量与绩效台账", description = "按 (zone=2, base_id) 隔离并按角色裁剪数据域与他人绩效金额")
    public ApiResult<BasePortalPerfLedgerResult> perfLedger(
            @RequestParam Long baseId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String kw) {
        List<Object> rows = List.copyOf(
                reportService.getPerfLedger(baseId, startDate, endDate, projectId, status, kw));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_PERF_LEDGER, rows,
                roles.current(), BasePortalPerfLedgerResult::new));
    }

    @GetMapping("/yield-monthly")
    @Operation(summary = "完成量月报", description = "仅任务负责人及以上可见，与产量与绩效台账同构矩阵口径")
    public ApiResult<BasePortalYieldMonthlyResult> yieldMonthly(
            @RequestParam Long baseId,
            @RequestParam(required = false) String ym,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String kw) {
        List<Object> rows = List.copyOf(
                reportService.getYieldMonthly(baseId, ym, projectId, status, kw));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_YIELD_MONTHLY, rows,
                roles.current(), BasePortalYieldMonthlyResult::new));
    }

    @GetMapping("/employee-home")
    @Operation(summary = "员工中心主页", description = "返回本人绩效明细、脱敏同计价产量、Top N 纯产量排行与已领取任务")
    public ApiResult<BasePortalEmployeeHomeResult> employeeHome(
            @RequestParam Long baseId,
            @RequestParam(required = false) String ym,
            @RequestParam(required = false) Integer topN) {
        List<Object> rows = List.of(reportService.getEmployeeHome(baseId, ym, topN));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_EMPLOYEE_HOME, rows,
                roles.current(), BasePortalEmployeeHomeResult::new));
    }

    @GetMapping("/dashboard")
    @Operation(summary = "基地看板", description = "仅任务负责人及以上可见，不含基本工资与实发工资")
    public ApiResult<BasePortalDashboardResult> dashboard(
            @RequestParam Long baseId,
            @RequestParam(required = false) String ym,
            @RequestParam(required = false) Long projectId) {
        List<Object> rows = List.copyOf(reportService.getDashboard(baseId, ym, projectId));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_DASHBOARD, rows,
                roles.current(), BasePortalDashboardResult::new));
    }
}
