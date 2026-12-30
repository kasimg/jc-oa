package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifisReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceDailiesReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceDailyReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceGroupReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceGroupsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceHolidaysReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceLogsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalancesReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemasReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveTypesReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceMonthliesReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyConfirmsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyReadResult;
import com.jc.oa.hros.attendance.dto.AttendancePunchesReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleLeavesReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulePlansReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulesReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceShiftsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceSpecialDaysReadResult;
import com.jc.oa.hros.attendance.service.AttendanceCalendarQueryService;
import com.jc.oa.hros.attendance.service.AttendanceHeaderFilterQueryService;
import com.jc.oa.hros.attendance.service.AttendanceLeaveBalanceLogQueryService;
import com.jc.oa.hros.attendance.service.AttendanceMonthlyFilterQueryService;
import com.jc.oa.hros.attendance.service.AttendanceMonthlyQueryService;
import com.jc.oa.hros.attendance.service.AttendanceQueryService;
import com.jc.oa.hros.attendance.service.AttendanceScheduleQueryService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考勤域读端点 (B9b 唯一读轨): GET /api/attendance/* 经 {@link ReadGate} 过闸出壳
 * {rows, hiddenColumns}; 分页与表头筛选走 {@link AttendanceHeaderFilterQueryService}。
 */
@Tag(name = "考勤-查询", description = "考勤组分页/详情(含成员)/打卡流水/日汇总/单人单日明细/月报表/单人月明细/假期余额 (读)")
@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final AttendanceQueryService queryService;
    private final AttendanceMonthlyQueryService monthlyQueryService;
    private final AttendanceCalendarQueryService calendarQueryService;
    private final AttendanceLeaveBalanceLogQueryService balanceLogQueryService;
    private final AttendanceScheduleQueryService scheduleQueryService;
    private final AttendanceHeaderFilterQueryService filterQueryService;
    private final AttendanceMonthlyFilterQueryService monthlyFilterQueryService;

    @GetMapping("/groups")
    @Operation(summary = "考勤组分页")
    public ApiResult<AttendanceGroupsReadResult> groups(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean enabled, @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey, @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_GROUPS,
                filterQueryService.groupPage(null, AttendanceConstants.KEY_GROUPS, true,
                        keyword, enabled, colFilters, sortKey, sortDir, page, size),
                roles.current(), AttendanceGroupsReadResult::new));
    }

    @GetMapping("/group")
    @Operation(summary = "考勤组详情")
    public ApiResult<AttendanceGroupReadResult> group(@RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_GROUP,
                queryService.groupDetail(OrgIdUtils.parseOrNull(id)),
                roles.current(), AttendanceGroupReadResult::new));
    }

    @GetMapping("/punches")
    @Operation(summary = "打卡流水分页")
    public ApiResult<AttendancePunchesReadResult> punches(@RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to,
            @RequestParam(required = false) String colFilters, @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_PUNCHES,
                filterQueryService.punchPage(OrgIdUtils.parseOrNull(employeeId), from, to,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), AttendancePunchesReadResult::new));
    }

    @GetMapping("/dailies")
    @Operation(summary = "日汇总分页")
    public ApiResult<AttendanceDailiesReadResult> dailies(@RequestParam(required = false) String employeeId,
            @RequestParam(required = false) Long status, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to, @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey, @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_DAILIES,
                filterQueryService.dailyPage(OrgIdUtils.parseOrNull(employeeId), status, from, to,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), AttendanceDailiesReadResult::new));
    }

    @GetMapping("/daily")
    @Operation(summary = "单人单日明细")
    public ApiResult<AttendanceDailyReadResult> daily(@RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String date) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_DAILY,
                queryService.dailyDetail(OrgIdUtils.parseOrNull(employeeId), date),
                roles.current(), AttendanceDailyReadResult::new));
    }

    @GetMapping("/monthlies")
    @Operation(summary = "月报表分页")
    public ApiResult<AttendanceMonthliesReadResult> monthlies(@RequestParam(required = false) String year,
            @RequestParam(required = false) String month, @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String departmentId, @RequestParam(required = false) String groupId,
            @RequestParam(required = false) Boolean hasException,
            @RequestParam(required = false) String colFilters, @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_MONTHLIES,
                monthlyFilterQueryService.monthlyPage(year, month, employeeId, departmentId, groupId,
                        hasException, colFilters, sortKey, sortDir, page, size),
                roles.current(), AttendanceMonthliesReadResult::new));
    }

    @GetMapping("/monthly")
    @Operation(summary = "单人月明细")
    public ApiResult<AttendanceMonthlyReadResult> monthly(@RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String year, @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_MONTHLY,
                monthlyQueryService.monthlyDetail(employeeId, year, month),
                roles.current(), AttendanceMonthlyReadResult::new));
    }

    @GetMapping("/monthly/confirms")
    @Operation(summary = "全局月度确认状态")
    public ApiResult<AttendanceMonthlyConfirmsReadResult> monthlyConfirms(
            @RequestParam(required = false) String year, @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_MONTHLY_CONFIRMS,
                monthlyQueryService.monthlyConfirms(year, month),
                roles.current(), AttendanceMonthlyConfirmsReadResult::new));
    }

    @GetMapping("/leave-balances")
    @Operation(summary = "假期余额")
    public ApiResult<AttendanceLeaveBalancesReadResult> leaveBalances(@RequestParam(required = false) String year,
            @RequestParam(required = false) String employeeId, @RequestParam(required = false) String employeeIds,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String colFilters, @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_LEAVE_BALANCES,
                monthlyFilterQueryService.balances(year, employeeId, employeeIds, departmentId,
                        colFilters, sortKey, sortDir),
                roles.current(), AttendanceLeaveBalancesReadResult::new));
    }

    @GetMapping("/shifts")
    @Operation(summary = "班次分页")
    public ApiResult<AttendanceShiftsReadResult> shifts(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters, @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SHIFTS,
                calendarQueryService.shiftPage(keyword, colFilters, sortKey, sortDir, page, size),
                roles.current(), AttendanceShiftsReadResult::new));
    }

    @GetMapping("/holidays")
    @Operation(summary = "节假日按年列表")
    public ApiResult<AttendanceHolidaysReadResult> holidays(@RequestParam(required = false) String year) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_HOLIDAYS,
                calendarQueryService.holidayList(year),
                roles.current(), AttendanceHolidaysReadResult::new));
    }

    @GetMapping("/card-points")
    @Operation(summary = "打卡地点分页")
    public ApiResult<AttendanceCardPointsReadResult> cardPoints(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters, @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_CARD_POINTS,
                calendarQueryService.cardPointPage(keyword, colFilters, sortKey, sortDir, page, size),
                roles.current(), AttendanceCardPointsReadResult::new));
    }

    @GetMapping("/card-wifis")
    @Operation(summary = "打卡 WiFi 分页")
    public ApiResult<AttendanceCardWifisReadResult> cardWifis(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters, @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_CARD_WIFIS,
                calendarQueryService.cardWifiPage(keyword, colFilters, sortKey, sortDir, page, size),
                roles.current(), AttendanceCardWifisReadResult::new));
    }

    @GetMapping("/group/special-days")
    @Operation(summary = "组级特殊日期列表")
    public ApiResult<AttendanceSpecialDaysReadResult> specialDays(
            @RequestParam(required = false) String groupId) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SPECIAL_DAYS,
                calendarQueryService.specialDays(OrgIdUtils.parseOrNull(groupId)),
                roles.current(), AttendanceSpecialDaysReadResult::new));
    }

    @GetMapping("/leave-types")
    @Operation(summary = "假种字典列表 (V146)")
    public ApiResult<AttendanceLeaveTypesReadResult> leaveTypes() {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_LEAVE_TYPES,
                calendarQueryService.leaveTypes(), roles.current(),
                AttendanceLeaveTypesReadResult::new));
    }

    @GetMapping("/leave-schemas")
    @Operation(summary = "假期方案列表 (V146)")
    public ApiResult<AttendanceLeaveSchemasReadResult> leaveSchemas() {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_LEAVE_SCHEMAS,
                calendarQueryService.leaveSchemas(), roles.current(),
                AttendanceLeaveSchemasReadResult::new));
    }

    @GetMapping("/leave-balance-logs")
    @Operation(summary = "余额变动流水 (V146)")
    public ApiResult<AttendanceLeaveBalanceLogsReadResult> leaveBalanceLogs(
            @RequestParam(required = false) String year, @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) Integer leaveType) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_LEAVE_BALANCE_LOGS,
                balanceLogQueryService.logs(year, employeeId, leaveType), roles.current(),
                AttendanceLeaveBalanceLogsReadResult::new));
    }

    @GetMapping("/schedules")
    @Operation(summary = "排班表 (V148)")
    public ApiResult<AttendanceSchedulesReadResult> schedules(
            @RequestParam(required = false) String from, @RequestParam(required = false) String to,
            @RequestParam(required = false) String groupId, @RequestParam(required = false) String employeeId) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SCHEDULES,
                scheduleQueryService.schedules(from, to, groupId, employeeId),
                roles.current(), AttendanceSchedulesReadResult::new));
    }

    @GetMapping("/schedule-leaves")
    @Operation(summary = "排班请假覆盖 (V149)")
    public ApiResult<AttendanceScheduleLeavesReadResult> scheduleLeaves(
            @RequestParam(required = false) String from, @RequestParam(required = false) String to,
            @RequestParam(required = false) String employeeId) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SCHEDULE_LEAVES,
                scheduleQueryService.leaves(from, to, employeeId),
                roles.current(), AttendanceScheduleLeavesReadResult::new));
    }

    @GetMapping("/schedule-plans")
    @Operation(summary = "周期计划列表 (V148)")
    public ApiResult<AttendanceSchedulePlansReadResult> schedulePlans(
            @RequestParam(required = false) String groupId) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SCHEDULE_PLANS,
                scheduleQueryService.plans(groupId), roles.current(),
                AttendanceSchedulePlansReadResult::new));
    }
}
