package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceExportTexts;
import com.jc.oa.hros.attendance.dto.AttendanceExportView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyGridSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyGridSupport.GridRow;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyXlsxSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyXlsxSupport.AnnualRow;
import com.jc.oa.hros.attendance.util.AttendanceExportFileStore;
import com.jc.oa.hros.attendance.util.AttendanceLeaveUtils;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤月报导出 (V149 CSV → V199 E4 xlsx 两页, POST /api/attendance/monthly/export): 按年月取月报行
 * (与读口 monthlies 同一查询单源, 带部门/异常筛选) + 当月日结行 → 页1 人×日网格 (日格文案/加班 min/行汇总/备注);
 * 当年年假日结 + 余额 → 页2 年假统计 (入职时间/去年剩余/当年授予/各月用/总计/剩余)。落域受控目录返回下载 url。
 * 网格/日格文案装配单源 AttendanceMonthlyGridSupport; 工作簿装配 AttendanceMonthlyXlsxSupport (POI)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceReportExportService {

    private static final int EXPORT_PAGE_MAX = 500;

    private final AttendanceMonthlyQueryService monthlyQueryService;
    private final AttendanceMonthlyFilterQueryService monthlyFilterQueryService;
    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceOvertimeCreditQuery overtimeCreditQuery;
    private final AttendanceQueryService queryService;
    private final AttendanceLeaveBalanceAdjustWriteService adjustService;
    private final AttendanceLeaveBalanceQueryService balanceQueryService;
    private final AttendanceExportFileStore fileStore;
    private final AttendanceFactory factory;

    @Transactional(readOnly = true)
    public AttendanceExportView exportMonthly(String year, String month, String employeeId,
            String departmentId, Boolean hasException) throws Exception {
        return exportMonthly(year, month, employeeId, departmentId, null, hasException,
                null, null, null);
    }

    @Transactional(readOnly = true)
    public AttendanceExportView exportMonthly(String year, String month, String employeeId,
            String departmentId, String groupId, Boolean hasException,
            String colFilters, String sortKey, String sortDir) throws Exception {
        YearMonth ym = YearMonth.of(factory.requireYear(year), factory.requireMonth(month));
        String y = String.valueOf(ym.getYear());
        String m = String.valueOf(ym.getMonthValue());
        List<AttendanceMonthlyView> monthlies = OaTexts.hasText(groupId)
                || OaTexts.hasText(colFilters) || OaTexts.hasText(sortKey)
                ? monthlyFilterQueryService.monthlyPage(y, m, employeeId, departmentId, groupId,
                        hasException, colFilters, sortKey, sortDir, 1, EXPORT_PAGE_MAX).rows()
                : monthlyQueryService.monthlyPage(y, m, employeeId, departmentId,
                        null, hasException, 1, EXPORT_PAGE_MAX).rows();
        return exportMonthlies(ym, monthlies);
    }

    /** 总部月报 xlsx 导出入口 */
    @Transactional(readOnly = true)
    public AttendanceExportView exportMonthlies(YearMonth ym, List<AttendanceMonthlyView> monthlies)
            throws Exception {
        return exportMonthlies(ym, monthlies, null);
    }

    /** 基地考勤与总部月报共用 xlsx 生成单源 (已按域完成可见性裁剪的月报行集 → 两页工作簿；baseId 非空时落基地隔离目录) */
    @Transactional(readOnly = true)
    public AttendanceExportView exportMonthlies(YearMonth ym, List<AttendanceMonthlyView> monthlies, Long baseId)
            throws Exception {
        List<Long> employeeIds = monthlies.stream().map(AttendanceMonthlyView::employeeId).toList();
        Map<Long, List<AttendanceDailyEntity>> monthDays = daysByEmployee(employeeIds, ym.atDay(1).getYear(),
                ym.getMonthValue(), ym.getMonthValue());
        Map<Long, List<AttendanceDailyEntity>> yearDays = daysByEmployee(employeeIds, ym.getYear(), 1, 12);
        Map<Long, EmployeeRow> employees = queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(EmployeeRow::employeeId, Function.identity(), (a, b) -> a));
        Map<Long, Map<Integer, Integer>> overtimeByEmployee = overtimeByDay(ym);
        List<GridRow> grid = new ArrayList<>();
        List<AnnualRow> annual = new ArrayList<>();
        for (AttendanceMonthlyView m : monthlies) {
            grid.add(AttendanceMonthlyGridSupport.row(m.employeeId(), m.employeeName(), ym,
                    monthDays.getOrDefault(m.employeeId(), List.of()),
                    overtimeByEmployee.getOrDefault(m.employeeId(), Map.of()), m));
            annual.add(annualRow(m, employees.get(m.employeeId()), yearDays.getOrDefault(m.employeeId(), List.of()), ym.getYear()));
        }
        String monthText = String.format(AttendanceExportTexts.EXPORT_MONTH_FORMAT, ym.getMonthValue());
        String displayName = String.format(AttendanceArchiveConstants.XLSX_NAME_TEMPLATE, ym.getYear(), monthText);
        byte[] content = AttendanceMonthlyXlsxSupport.build(ym, grid, annual);
        if (baseId != null) {
            String rel = fileStore.storeBaseXlsx(baseId, displayName, content);
            return new AttendanceExportView(String.format(AttendanceExportTexts.BASE_EXPORT_URL_TEMPLATE, baseId, rel));
        }
        String rel = fileStore.storeXlsx(displayName, content);
        return new AttendanceExportView(AttendanceExportTexts.EXPORT_URL_PREFIX + rel);
    }

    /** 员工集 × [fromMonth, toMonth] 日结行按员工分组 (空员工集短路) */
    private Map<Long, List<AttendanceDailyEntity>> daysByEmployee(List<Long> employeeIds, int year,
            int fromMonth, int toMonth) {
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        return dailyMapper.selectList(Wrappers.<AttendanceDailyEntity>lambdaQuery()
                        .in(AttendanceDailyEntity::getEmployeeId, employeeIds)
                        .ge(AttendanceDailyEntity::getWorkDate, YearMonth.of(year, fromMonth).atDay(1))
                        .le(AttendanceDailyEntity::getWorkDate, YearMonth.of(year, toMonth).atEndOfMonth()))
                .stream().collect(Collectors.groupingBy(AttendanceDailyEntity::getEmployeeId));
    }

    /** 当月入账加班 min 按员工×几号 (调休转入流水回溯单据日期; 休息日加班也有格; 单据判据在审批窗口) */
    private Map<Long, Map<Integer, Integer>> overtimeByDay(YearMonth ym) {
        return overtimeCreditQuery.rowsBetween(ym.atDay(1), ym.atEndOfMonth()).stream()
                .collect(Collectors.groupingBy(AttendanceOvertimeCreditQuery.OvertimeCreditRow::employeeId,
                        Collectors.toMap(row -> row.workDate().getDayOfMonth(), row -> (int) row.minutes(), Integer::sum)));
    }

    /** 年假统计行: 各月年假折天 (请假日 status=6 leave_type=5, 半天 0.5) + 去年/当年余额 (流水派生) */
    private AnnualRow annualRow(AttendanceMonthlyView m, EmployeeRow employee,
            List<AttendanceDailyEntity> yearDays, int year) {
        List<BigDecimal> monthUsed = new ArrayList<>(Collections.nCopies(12, BigDecimal.ZERO));
        for (AttendanceDailyEntity d : yearDays) {
            boolean annualLeave = Integer.valueOf(AttendanceDailyStatusEnum.LEAVE.code()).equals(d.getStatus())
                    && Integer.valueOf(AttendanceLeaveTypeEnum.ANNUAL.code()).equals(d.getLeaveType());
            if (!annualLeave) {
                continue;
            }
            int idx = d.getWorkDate().getMonthValue() - 1;
            boolean half = Integer.valueOf(AttendanceConstants.DAILY_PORTION_HALF).equals(d.getLeavePortion());
            monthUsed.set(idx, monthUsed.get(idx).add(half ? AttendanceLeaveUtils.HALF_DAY : AttendanceLeaveUtils.FULL_DAY));
        }
        int annualCode = AttendanceLeaveTypeEnum.ANNUAL.code();
        return new AnnualRow(m.employeeName(), employee == null ? null : employee.hireDate(),
                adjustService.balanceAfter(m.employeeId(), annualCode, year - 1, BigDecimal.ZERO),
                balanceQueryService.grantedDaysOf(m.employeeId(), annualCode, year), monthUsed,
                adjustService.balanceAfter(m.employeeId(), annualCode, year, BigDecimal.ZERO));
    }
}
