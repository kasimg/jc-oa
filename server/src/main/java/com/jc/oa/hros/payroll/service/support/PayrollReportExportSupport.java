package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.sheet.CsvUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollReportExportView;
import com.jc.oa.hros.payroll.dto.PayrollReportPeriodRequest;
import com.jc.oa.hros.payroll.service.PayrollReportReadService;
import java.util.ArrayList;
import java.util.List;

/** 薪酬报表三表 CSV 组装 (普通/保密区控制器共用; 数据读仍由 PayrollReportReadService 按区过滤)。 */
public final class PayrollReportExportSupport {
    private PayrollReportExportSupport() {
    }

    public static PayrollReportExportView exportMonthly(PayrollReportReadService service, PayrollReportPeriodRequest req) {
        List<List<String>> rows = new ArrayList<>();
        for (var r : service.monthlySummary(req.year(), orZero(req.month()))) {
            rows.add(List.of(r.groupName(), String.valueOf(r.headcount()),
                    r.grossTotal().toPlainString(), r.taxTotal().toPlainString(), r.netTotal().toPlainString()));
        }
        return view(PayrollConstants.REPORT_MONTHLY_CSV_HEADER, rows);
    }

    public static PayrollReportExportView exportTax(PayrollReportReadService service, PayrollReportPeriodRequest req) {
        List<List<String>> rows = new ArrayList<>();
        for (var r : service.taxYear(req.year())) {
            rows.add(List.of(r.employeeName(), String.valueOf(r.monthCount()),
                    r.grossTotal().toPlainString(), r.taxTotal().toPlainString(), r.netTotal().toPlainString()));
        }
        return view(PayrollConstants.REPORT_TAX_CSV_HEADER, rows);
    }

    public static PayrollReportExportView exportDept(PayrollReportReadService service, PayrollReportPeriodRequest req) {
        List<List<String>> rows = new ArrayList<>();
        for (var r : service.deptCost(req.year(), orZero(req.month()))) {
            rows.add(List.of(r.departmentName(), String.valueOf(r.headcount()),
                    r.grossTotal().toPlainString(), r.socialCompanyTotal().toPlainString()));
        }
        return view(PayrollConstants.REPORT_DEPT_CSV_HEADER, rows);
    }

    private static PayrollReportExportView view(List<String> header, List<List<String>> rows) {
        return new PayrollReportExportView(CsvUtils.renderCsv(header, rows), rows.size());
    }

    private static int orZero(Integer month) {
        return month == null ? 0 : month;
    }
}
