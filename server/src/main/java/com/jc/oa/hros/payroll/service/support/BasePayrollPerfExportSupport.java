package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.service.BasePerfRuleValidator;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.AttStatsSnapshot;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.DailyDetailRow;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.DetailPerfResult;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.EmpSnapshotRow;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.SnapshotData;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.TaskSettleSnapshot;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.ZeroReason;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 基地项目绩效核对导出装配 (V465 ticket 08): 严格读取快照数据, 绝不重读实时规则或量结.
 */
public final class BasePayrollPerfExportSupport {

    private static final String[] HEADERS = {
        "姓名", "工号", "出勤天数", "应出勤天数", "迟到/早退/缺卡/旷工/请假",
        "项目", "执行计价明细", "绩效规则", "量结状态与版本",
        "逐日产量明细", "月汇总产量", "明细绩效(元)", "人员项目绩效合计(元)",
        "异常/按零计原因", "应发工资", "个税", "实发工资", "快照状态", "封账版本"
    };

    private BasePayrollPerfExportSupport() {
    }

    public static byte[] buildReconcileXlsx(SnapshotData data, String statusText, int sealVersion) {
        Map<Long, List<TaskSettleSnapshot>> tasksByDetail = data.tasks().stream()
                .filter(t -> t.pricingDetailId() != null)
                .collect(Collectors.groupingBy(TaskSettleSnapshot::pricingDetailId,
                        LinkedHashMap::new, Collectors.toList()));
        List<List<String>> rows = new ArrayList<>();
        for (EmpSnapshotRow emp : data.employees()) {
            if (emp.details() == null || emp.details().isEmpty()) {
                rows.add(buildEmptyDetailRow(emp, statusText, sealVersion));
                continue;
            }
            for (DetailPerfResult detail : emp.details()) {
                rows.add(buildDetailRow(emp, detail, tasksByDetail.getOrDefault(detail.pricingDetailId(), List.of()),
                        statusText, sealVersion));
            }
        }
        return SheetTextUtils.write("基地项目绩效核对", HEADERS, rows, PayrollErrorCode.EXPORT_FAILED::of);
    }

    private static List<String> buildEmptyDetailRow(EmpSnapshotRow emp, String statusText, int sealVersion) {
        return List.of(
                OaTexts.text(emp.employeeName()),
                OaTexts.text(emp.empNo()),
                attDaysText(emp.attStats()),
                shouldDaysText(emp.attStats()),
                attAnomalyText(emp.attStats()),
                OaConstants.EMPTY,
                OaConstants.EMPTY,
                OaConstants.EMPTY,
                OaConstants.EMPTY,
                OaConstants.EMPTY,
                "0",
                "0.00",
                OaMoneyUtils.moneyText(emp.perfAmount()),
                joinReasons(emp.zeroReasons()),
                OaMoneyUtils.moneyText(emp.grossAmount()),
                OaMoneyUtils.moneyText(emp.taxAmount()),
                OaMoneyUtils.moneyText(emp.netAmount()),
                OaTexts.text(statusText),
                String.valueOf(sealVersion));
    }

    private static List<String> buildDetailRow(EmpSnapshotRow emp, DetailPerfResult d,
            List<TaskSettleSnapshot> tasks, String statusText, int sealVersion) {
        return List.of(
                OaTexts.text(emp.employeeName()),
                OaTexts.text(emp.empNo()),
                attDaysText(emp.attStats()),
                shouldDaysText(emp.attStats()),
                attAnomalyText(emp.attStats()),
                OaTexts.text(d.projectName()),
                BasePayrollPerfCalcSupport.detailLabel(d.dataType(), d.unit()),
                ruleText(d),
                settleVersionText(d, tasks),
                dailyText(d.dailyRows()),
                OaMoneyUtils.decText(d.settledMonthlyQty()),
                OaMoneyUtils.moneyText(d.perfAmount()),
                OaMoneyUtils.moneyText(emp.perfAmount()),
                joinReasons(d.zeroReasons()),
                OaMoneyUtils.moneyText(emp.grossAmount()),
                OaMoneyUtils.moneyText(emp.taxAmount()),
                OaMoneyUtils.moneyText(emp.netAmount()),
                OaTexts.text(statusText),
                String.valueOf(sealVersion));
    }

    private static String attDaysText(AttStatsSnapshot att) {
        return att == null || att.attendDays() == null ? "0" : OaMoneyUtils.decText(att.attendDays());
    }

    private static String shouldDaysText(AttStatsSnapshot att) {
        return att == null || att.shouldDays() == null ? "0" : String.valueOf(att.shouldDays());
    }

    private static String attAnomalyText(AttStatsSnapshot att) {
        if (att == null) {
            return "0/0/0/0/0";
        }
        return String.format("%d/%d/%d/%d/%s",
                nvlInt(att.lateCount()), nvlInt(att.earlyCount()), nvlInt(att.missCardCount()),
                nvlInt(att.absentDays()), OaMoneyUtils.decText(att.leaveDays()));
    }

    private static int nvlInt(Integer val) {
        return val == null ? 0 : val;
    }

    private static String ruleText(DetailPerfResult d) {
        if (d.ruleId() == null) {
            return "未配置规则";
        }
        String cyc = BasePerfRuleValidator.CYCLE_DAILY.equals(d.cycleType())
                ? BasePayrollPerfCalcSupport.CYCLE_DAILY_TEXT : BasePayrollPerfCalcSupport.CYCLE_MONTHLY_TEXT;
        return String.format("%s(v%d) 保底%s/基础%s/超额%s",
                cyc, d.ruleVersion(), OaMoneyUtils.decText(d.floorQty()),
                OaMoneyUtils.decText(d.basePerf()), OaMoneyUtils.decText(d.overUnitPrice()));
    }

    private static String settleVersionText(DetailPerfResult d, List<TaskSettleSnapshot> tasks) {
        List<String> parts = new ArrayList<>();
        for (TaskSettleSnapshot t : tasks) {
            if (t.settleId() != null) {
                parts.add(String.format("%s:已量结v%d", t.title(), t.versionNo()));
            }
        }
        if (d.unsettledTasks() != null) {
            for (var u : d.unsettledTasks()) {
                parts.add(String.format("%s:未量结(%s)", u.taskTitle(), OaMoneyUtils.decText(u.qty())));
            }
        }
        return parts.isEmpty() ? "-" : String.join("；", parts);
    }

    private static String dailyText(List<DailyDetailRow> dailyRows) {
        if (dailyRows == null || dailyRows.isEmpty()) {
            return "-";
        }
        return dailyRows.stream()
                .map(r -> r.reportDate() + ":" + OaMoneyUtils.decText(r.mergedQty()))
                .collect(Collectors.joining("; "));
    }

    private static String joinReasons(List<ZeroReason> reasons) {
        if (reasons == null || reasons.isEmpty()) {
            return OaConstants.EMPTY;
        }
        return reasons.stream().map(ZeroReason::message).collect(Collectors.joining("；"));
    }
}
