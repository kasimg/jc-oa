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
import com.jc.oa.hros.attendance.service.AttendancePeriodService.PeriodWindow;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyGridSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyGridSupport.GridRow;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyXlsxSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyXlsxSupport.AnnualRow;
import com.jc.oa.hros.attendance.util.AttendanceExportFileStore;
import com.jc.oa.hros.attendance.util.AttendanceLeaveUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤月报导出 (V149 CSV → V199 E4 xlsx 两页, POST /api/attendance/monthly/export):
 * 普通考勤组按自然月输出人×日网格; 保密区排班制组按 21~20 周期 (上月21~本月20) 输出
 * 日期列轴 (M/D 表头, 标题带周期区间), 同月混排时取并集日期轴并对窗外格留空。
 * 网格/日格文案单源 AttendanceMonthlyGridSupport; 工作簿装配 AttendanceMonthlyXlsxSupport。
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
    private final AttendancePeriodService periodService;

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

    /** 基地考勤与总部月报共用 xlsx 生成单源 (baseId 非空时落基地隔离目录) */
    @Transactional(readOnly = true)
    public AttendanceExportView exportMonthlies(YearMonth ym, List<AttendanceMonthlyView> monthlies,
            Long baseId) throws Exception {
        List<Long> employeeIds = monthlies.stream().map(AttendanceMonthlyView::employeeId).toList();
        Map<Long, PeriodWindow> windows = windowsOf(monthlies, ym);
        boolean period = windows.values().stream().anyMatch(PeriodWindow::special);
        List<LocalDate> axisDates = period ? periodAxis(windows.values()) : calendarAxis(ym);
        List<GridRow> grid = gridRows(ym, monthlies, employeeIds, windows, axisDates, period);
        List<AnnualRow> annual = annualRows(ym, monthlies);
        byte[] content = period
                ? AttendanceMonthlyXlsxSupport.buildPeriod(ym, periodTitle(ym, axisDates),
                        axisDates, grid, annual)
                : AttendanceMonthlyXlsxSupport.build(ym, grid, annual);
        String monthText = String.format(AttendanceExportTexts.EXPORT_MONTH_FORMAT, ym.getMonthValue());
        String displayName = String.format(AttendanceArchiveConstants.XLSX_NAME_TEMPLATE,
                ym.getYear(), monthText);
        if (baseId != null) {
            String rel = fileStore.storeBaseXlsx(baseId, displayName, content);
            return new AttendanceExportView(String.format(
                    AttendanceExportTexts.BASE_EXPORT_URL_TEMPLATE, baseId, rel));
        }
        String rel = fileStore.storeXlsx(displayName, content);
        return new AttendanceExportView(AttendanceExportTexts.EXPORT_URL_PREFIX + rel);
    }

    private Map<Long, PeriodWindow> windowsOf(List<AttendanceMonthlyView> monthlies, YearMonth ym) {
        Map<Long, PeriodWindow> windows = new LinkedHashMap<>();
        for (AttendanceMonthlyView m : monthlies) {
            windows.put(m.employeeId(), periodService.ofEmployee(m.employeeId(), ym));
        }
        return windows;
    }

    private List<GridRow> gridRows(YearMonth ym, List<AttendanceMonthlyView> monthlies,
            List<Long> employeeIds, Map<Long, PeriodWindow> windows, List<LocalDate> axisDates,
            boolean period) {
        if (period) {
            return periodGridRows(ym, monthlies, employeeIds, windows, axisDates);
        }
        Map<Long, List<AttendanceDailyEntity>> monthDays = daysByEmployee(employeeIds,
                ym.getYear(), ym.getMonthValue(), ym.getMonthValue());
        Map<Long, Map<Integer, Integer>> overtime = overtimeByDay(ym);
        return monthlies.stream().map(m -> AttendanceMonthlyGridSupport.row(m.employeeId(),
                m.employeeName(), ym, monthDays.getOrDefault(m.employeeId(), List.of()),
                overtime.getOrDefault(m.employeeId(), Map.of()), m)).toList();
    }

    private List<GridRow> periodGridRows(YearMonth ym, List<AttendanceMonthlyView> monthlies,
            List<Long> employeeIds, Map<Long, PeriodWindow> windows, List<LocalDate> axisDates) {
        LocalDate min = axisDates.get(0);
        LocalDate max = axisDates.get(axisDates.size() - 1);
        Map<Long, List<AttendanceDailyEntity>> daysByEmp = daysBetween(employeeIds, min, max);
        Map<Long, Map<LocalDate, Integer>> overtime = overtimeByDate(min, max);
        List<GridRow> grid = new ArrayList<>();
        for (AttendanceMonthlyView m : monthlies) {
            PeriodWindow window = windows.get(m.employeeId());
            List<AttendanceDailyEntity> days = daysByEmp.getOrDefault(m.employeeId(), List.of())
                    .stream().filter(d -> window.contains(d.getWorkDate())).toList();
            Map<LocalDate, Integer> ot = overtime.getOrDefault(m.employeeId(), Map.of())
                    .entrySet().stream().filter(e -> window.contains(e.getKey()))
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
            grid.add(AttendanceMonthlyGridSupport.row(m.employeeId(), m.employeeName(), ym,
                    axisDates, days, ot, m));
        }
        return grid;
    }

    private List<AnnualRow> annualRows(YearMonth ym, List<AttendanceMonthlyView> monthlies) {
        List<Long> employeeIds = monthlies.stream().map(AttendanceMonthlyView::employeeId).toList();
        Map<Long, List<AttendanceDailyEntity>> yearDays = daysByEmployee(employeeIds, ym.getYear(), 1, 12);
        Map<Long, EmployeeRow> employees = queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(EmployeeRow::employeeId, Function.identity(), (a, b) -> a));
        return monthlies.stream().map(m -> annualRow(m, employees.get(m.employeeId()),
                yearDays.getOrDefault(m.employeeId(), List.of()), ym.getYear())).toList();
    }

    private static List<LocalDate> calendarAxis(YearMonth ym) {
        List<LocalDate> dates = new ArrayList<>();
        for (int d = 1; d <= ym.lengthOfMonth(); d++) {
            dates.add(ym.atDay(d));
        }
        return dates;
    }

    private static List<LocalDate> periodAxis(Collection<PeriodWindow> windows) {
        TreeSet<LocalDate> dates = new TreeSet<>();
        for (PeriodWindow window : windows) {
            for (LocalDate d = window.start(); !d.isAfter(window.end()); d = d.plusDays(1)) {
                dates.add(d);
            }
        }
        return new ArrayList<>(dates);
    }

    private static String periodTitle(YearMonth ym, List<LocalDate> axisDates) {
        return String.format(AttendanceArchiveConstants.XLSX_PERIOD_TITLE_TEMPLATE,
                ym.getYear(), ym.getMonthValue(), axisDates.get(0), axisDates.get(axisDates.size() - 1));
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

    private Map<Long, List<AttendanceDailyEntity>> daysBetween(List<Long> employeeIds,
            LocalDate from, LocalDate to) {
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        return dailyMapper.selectList(Wrappers.<AttendanceDailyEntity>lambdaQuery()
                        .in(AttendanceDailyEntity::getEmployeeId, employeeIds)
                        .ge(AttendanceDailyEntity::getWorkDate, from)
                        .le(AttendanceDailyEntity::getWorkDate, to))
                .stream().collect(Collectors.groupingBy(AttendanceDailyEntity::getEmployeeId));
    }

    /** 当月入账加班 min 按员工×几号 (调休转入流水回溯单据日期; 休息日加班也有格) */
    private Map<Long, Map<Integer, Integer>> overtimeByDay(YearMonth ym) {
        return overtimeCreditQuery.rowsBetween(ym.atDay(1), ym.atEndOfMonth()).stream()
                .collect(Collectors.groupingBy(AttendanceOvertimeCreditQuery.OvertimeCreditRow::employeeId,
                        Collectors.toMap(row -> row.workDate().getDayOfMonth(),
                                row -> (int) row.minutes(), Integer::sum)));
    }

    private Map<Long, Map<LocalDate, Integer>> overtimeByDate(LocalDate from, LocalDate to) {
        return overtimeCreditQuery.rowsBetween(from, to).stream()
                .collect(Collectors.groupingBy(AttendanceOvertimeCreditQuery.OvertimeCreditRow::employeeId,
                        Collectors.toMap(AttendanceOvertimeCreditQuery.OvertimeCreditRow::workDate,
                                row -> (int) row.minutes(), Integer::sum)));
    }

    /** 年假统计行: 各月年假折天 + 去年/当年余额 (流水派生) */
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