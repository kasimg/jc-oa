package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointsFacetsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifisFacetsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceDailiesFacetsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceGroupsFacetsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalancesFacetsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceMonthliesFacetsReadResult;
import com.jc.oa.hros.attendance.dto.AttendancePunchesFacetsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceShiftsFacetsReadResult;
import com.jc.oa.hros.attendance.service.AttendanceCalendarQueryService;
import com.jc.oa.hros.attendance.service.AttendanceHeaderFilterQueryService;
import com.jc.oa.hros.attendance.service.AttendanceMonthlyFilterQueryService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考勤域交叉分面读端点 (与主列表共享 ReadGate 权限键、筛选参数与组织数据范围)。
 */
@Tag(name = "考勤-分面查询", description = "考勤组/打卡/日结/月报/假期余额/班次/打卡点/WiFi 交叉分面")
@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceFacetsReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final AttendanceHeaderFilterQueryService filterQueryService;
    private final AttendanceMonthlyFilterQueryService monthlyFilterQueryService;
    private final AttendanceCalendarQueryService calendarQueryService;

    @GetMapping("/groups/facets")
    @Operation(summary = "考勤组列交叉分面")
    public ApiResult<AttendanceGroupsFacetsReadResult> groupFacets(
            @RequestParam(required = false) String keyword, @RequestParam(required = false) Boolean enabled,
            @RequestParam(required = false) String colFilters, @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir, @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw, @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_GROUPS,
                filterQueryService.groupFacets(null, AttendanceConstants.KEY_GROUPS, true,
                        keyword, enabled, colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), AttendanceGroupsFacetsReadResult::new));
    }

    @GetMapping("/punches/facets")
    @Operation(summary = "打卡流水列交叉分面")
    public ApiResult<AttendancePunchesFacetsReadResult> punchFacets(
            @RequestParam(required = false) String employeeId, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to, @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey, @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol, @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_PUNCHES,
                filterQueryService.punchFacets(OrgIdUtils.parseOrNull(employeeId), from, to,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), AttendancePunchesFacetsReadResult::new));
    }

    @GetMapping("/dailies/facets")
    @Operation(summary = "日汇总列交叉分面")
    public ApiResult<AttendanceDailiesFacetsReadResult> dailyFacets(
            @RequestParam(required = false) String employeeId, @RequestParam(required = false) Long status,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to,
            @RequestParam(required = false) String colFilters, @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir, @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw, @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_DAILIES,
                filterQueryService.dailyFacets(OrgIdUtils.parseOrNull(employeeId), status, from, to,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), AttendanceDailiesFacetsReadResult::new));
    }

    @GetMapping("/monthlies/facets")
    @Operation(summary = "月报表列交叉分面")
    public ApiResult<AttendanceMonthliesFacetsReadResult> monthlyFacets(
            @RequestParam(required = false) String year, @RequestParam(required = false) String month,
            @RequestParam(required = false) String employeeId, @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String groupId, @RequestParam(required = false) Boolean hasException,
            @RequestParam(required = false) String colFilters, @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir, @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw, @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_MONTHLIES,
                monthlyFilterQueryService.monthlyFacets(year, month, employeeId, departmentId, groupId,
                        hasException, colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), AttendanceMonthliesFacetsReadResult::new));
    }

    @GetMapping("/leave-balances/facets")
    @Operation(summary = "假期余额列交叉分面")
    public ApiResult<AttendanceLeaveBalancesFacetsReadResult> leaveBalanceFacets(
            @RequestParam(required = false) String year, @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String employeeIds, @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String colFilters, @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir, @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw, @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_LEAVE_BALANCES,
                monthlyFilterQueryService.balanceFacets(year, employeeId, employeeIds, departmentId,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), AttendanceLeaveBalancesFacetsReadResult::new));
    }

    @GetMapping("/shifts/facets")
    @Operation(summary = "班次列交叉分面")
    public ApiResult<AttendanceShiftsFacetsReadResult> shiftFacets(
            @RequestParam(required = false) String keyword, @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey, @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol, @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SHIFTS,
                calendarQueryService.shiftFacets(keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), AttendanceShiftsFacetsReadResult::new));
    }

    @GetMapping("/card-points/facets")
    @Operation(summary = "打卡地点列交叉分面")
    public ApiResult<AttendanceCardPointsFacetsReadResult> cardPointFacets(
            @RequestParam(required = false) String keyword, @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey, @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol, @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_CARD_POINTS,
                calendarQueryService.cardPointFacets(keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), AttendanceCardPointsFacetsReadResult::new));
    }

    @GetMapping("/card-wifis/facets")
    @Operation(summary = "打卡 WiFi 列交叉分面")
    public ApiResult<AttendanceCardWifisFacetsReadResult> cardWifiFacets(
            @RequestParam(required = false) String keyword, @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey, @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol, @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_CARD_WIFIS,
                calendarQueryService.cardWifiFacets(keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), AttendanceCardWifisFacetsReadResult::new));
    }
}
