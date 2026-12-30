package com.jc.oa.hros.payroll.controller;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.PayrollReportExportView;
import com.jc.oa.hros.payroll.dto.PayrollReportPeriodRequest;
import com.jc.oa.hros.payroll.service.PayrollReportReadService;
import com.jc.oa.hros.payroll.service.support.PayrollReportExportSupport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 薪酬报表 CSV 导出写端点 (刀10): POST /api/payroll/report/export-monthly|export-tax|
 * export-dept (受控导出照月表形态, 文本回传前端落盘); 读面三台账 + 逐月统计在
 * {@link PayrollReportReadController}。
 */
@Tag(name = "薪酬-报表导出", description = "月度工资汇总/年度个税/部门人力成本 三表 CSV (刀10)")
@RestController
@RequestMapping("/api/payroll-confidential/report")
@RequiredArgsConstructor
public class PayrollConfidentialReportController {

    private final PayrollReportReadService reportReadService;

    @RequiresPoint(PayrollConfidentialConstants.CONF_REPORT_EXPORT_POINT)
    @PostMapping("/export-monthly")
    @Operation(summary = "月度工资汇总 CSV", description = "组×月行 (人数/应发/个税/实发); month 空 = 全年逐组合计")
    public ApiResult<PayrollReportExportView> exportMonthly(
            @Valid @RequestBody PayrollReportPeriodRequest req) {
        return ApiResult.ok(PayrollReportExportSupport.exportMonthly(reportReadService, req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_REPORT_EXPORT_POINT)
    @PostMapping("/export-tax")
    @Operation(summary = "年度个税 CSV", description = "员工×年行 (计薪月数/应发/个税/实发累计)")
    public ApiResult<PayrollReportExportView> exportTax(
            @Valid @RequestBody PayrollReportPeriodRequest req) {
        return ApiResult.ok(PayrollReportExportSupport.exportTax(reportReadService, req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_REPORT_EXPORT_POINT)
    @PostMapping("/export-dept")
    @Operation(summary = "部门人力成本 CSV", description = "部门×月行 (人数/应发合计/社保单位成本); month 空 = 全年")
    public ApiResult<PayrollReportExportView> exportDept(
            @Valid @RequestBody PayrollReportPeriodRequest req) {
        return ApiResult.ok(PayrollReportExportSupport.exportDept(reportReadService, req));
    }

}
