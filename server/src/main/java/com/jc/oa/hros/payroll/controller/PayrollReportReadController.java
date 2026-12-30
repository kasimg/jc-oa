package com.jc.oa.hros.payroll.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollReportDeptReadResult;
import com.jc.oa.hros.payroll.dto.PayrollReportMonthlyReadResult;
import com.jc.oa.hros.payroll.dto.PayrollReportStatsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollReportTaxReadResult;
import com.jc.oa.hros.payroll.service.PayrollReportReadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 薪酬报表读端点 (刀10; B9b 唯一读轨): GET /api/payroll/report/monthly-summary |
 * tax-year | dept-cost | stats 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns}。
 */
@Tag(name = "薪酬-报表查询", description = "月度工资汇总/年度个税/部门成本/年度逐月统计读 (刀10)")
@RestController
@RequestMapping({"/api/payroll/report", "/api/payroll-confidential/report"})
@RequiredArgsConstructor
public class PayrollReportReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PayrollReportReadService reportReadService;

    @GetMapping("/monthly-summary")
    @Operation(summary = "月度工资汇总", description = "组×月行 (人数/应发/个税/实发); month 空 = 全年逐组合计")
    public ApiResult<PayrollReportMonthlyReadResult> monthlySummary(
            @RequestParam int year,
            @RequestParam(required = false) Integer month) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_REPORT_MONTHLY,
                reportReadService.monthlySummary(year, month == null ? 0 : month),
                roles.current(), PayrollReportMonthlyReadResult::new));
    }

    @GetMapping("/tax-year")
    @Operation(summary = "年度个税", description = "员工×年行 (计薪月数 + 三金额累计)")
    public ApiResult<PayrollReportTaxReadResult> taxYear(@RequestParam int year) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_REPORT_TAX,
                reportReadService.taxYear(year), roles.current(), PayrollReportTaxReadResult::new));
    }

    @GetMapping("/dept-cost")
    @Operation(summary = "部门人力成本", description = "部门×月行 (人数/应发合计); month 空 = 全年")
    public ApiResult<PayrollReportDeptReadResult> deptCost(
            @RequestParam int year,
            @RequestParam(required = false) Integer month) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_REPORT_DEPT,
                reportReadService.deptCost(year, month == null ? 0 : month),
                roles.current(), PayrollReportDeptReadResult::new));
    }

    @GetMapping("/stats")
    @Operation(summary = "年度逐月统计", description = "三图数据源 (薪资概况/薪资趋势/调薪分析): "
            + "12 个月计薪人数 + 应发/实发合计 + 调薪次数 (档案生效月计数)")
    public ApiResult<PayrollReportStatsReadResult> stats(@RequestParam int year) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_REPORT_STATS,
                reportReadService.stats(year), roles.current(), PayrollReportStatsReadResult::new));
    }
}
