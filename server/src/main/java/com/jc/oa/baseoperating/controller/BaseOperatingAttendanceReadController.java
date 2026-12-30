package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingAttDailyAdjustLogsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttGroupResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttGroupsFacetsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttGroupsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttMatrixResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttMonthliesFacetsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttMonthliesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttMonthlyResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttScheduleLeavesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttSchedulePlansResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttSchedulesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingAttShiftsResult;
import com.jc.oa.baseoperating.service.BaseOperatingAttendanceQuery;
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
 * 基地经营-考勤读端点（经 ReadGate 过闸 + 基地访问范围 + 历史固化 base_id 鉴权）。
 */
@Tag(name = "基地经营-考勤读", description = "基地考勤组 / 排班 / 矩阵 / 月报与历史快照查询")
@RestController
@RequestMapping("/api/base-operating/attendance")
@RequiredArgsConstructor
public class BaseOperatingAttendanceReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseOperatingAttendanceQuery query;

    @GetMapping("/groups")
    @Operation(summary = "基地考勤组分页")
    public ApiResult<BaseOperatingAttGroupsResult> groups(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_GROUPS,
                query.groups(baseId, keyword, enabled, colFilters, sortKey, sortDir, page, size),
                roles.current(), BaseOperatingAttGroupsResult::new));
    }

    @GetMapping("/groups/facets")
    @Operation(summary = "基地考勤组列交叉分面")
    public ApiResult<BaseOperatingAttGroupsFacetsResult> groupFacets(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_GROUPS,
                query.groupFacets(baseId, keyword, enabled, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), BaseOperatingAttGroupsFacetsResult::new));
    }

    @GetMapping("/group")
    @Operation(summary = "基地考勤组详情")
    public ApiResult<BaseOperatingAttGroupResult> group(
            @RequestParam(required = false) Long baseId,
            @RequestParam Long id) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_GROUP,
                query.groupDetail(baseId, id),
                roles.current(), BaseOperatingAttGroupResult::new));
    }

    @GetMapping("/shifts")
    @Operation(summary = "班次候选列表")
    public ApiResult<BaseOperatingAttShiftsResult> shifts(
            @RequestParam(required = false) Long baseId) {
        List<Object> rows = List.copyOf(query.shiftOptions(baseId));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_SHIFTS,
                rows, roles.current(), BaseOperatingAttShiftsResult::new));
    }

    @GetMapping("/schedules")
    @Operation(summary = "基地排班表")
    public ApiResult<BaseOperatingAttSchedulesResult> schedules(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String employeeId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_SCHEDULES,
                query.schedules(baseId, from, to, groupId, employeeId),
                roles.current(), BaseOperatingAttSchedulesResult::new));
    }

    @GetMapping("/schedule-leaves")
    @Operation(summary = "基地排班请假覆盖")
    public ApiResult<BaseOperatingAttScheduleLeavesResult> scheduleLeaves(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String employeeId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_SCHEDULE_LEAVES,
                query.scheduleLeaves(baseId, from, to, employeeId),
                roles.current(), BaseOperatingAttScheduleLeavesResult::new));
    }

    @GetMapping("/schedule-plans")
    @Operation(summary = "基地周期排班计划")
    public ApiResult<BaseOperatingAttSchedulePlansResult> schedulePlans(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String groupId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_SCHEDULE_PLANS,
                query.schedulePlans(baseId, groupId),
                roles.current(), BaseOperatingAttSchedulePlansResult::new));
    }

    @GetMapping("/matrix")
    @Operation(summary = "基地人×日考勤矩阵")
    public ApiResult<BaseOperatingAttMatrixResult> matrix(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String groupId) {
        List<Object> rows = List.copyOf(query.matrix(baseId, year, month, groupId));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_MATRIX,
                rows, roles.current(), BaseOperatingAttMatrixResult::new));
    }

    @GetMapping("/daily-adjust/logs")
    @Operation(summary = "基地日级调整留痕")
    public ApiResult<BaseOperatingAttDailyAdjustLogsResult> dailyAdjustLogs(
            @RequestParam(required = false) Long baseId,
            @RequestParam String employeeId,
            @RequestParam String date) {
        List<Object> rows = List.copyOf(query.adjustLogs(baseId, employeeId, date));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_DAILY_ADJUST_LOGS,
                rows, roles.current(), BaseOperatingAttDailyAdjustLogsResult::new));
    }

    @GetMapping("/monthlies")
    @Operation(summary = "基地考勤月报表（含历史封账固化归属）")
    public ApiResult<BaseOperatingAttMonthliesResult> monthlies(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) Boolean hasException,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_MONTHLIES,
                query.monthlies(baseId, year, month, groupId, hasException,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), BaseOperatingAttMonthliesResult::new));
    }

    @GetMapping("/monthlies/facets")
    @Operation(summary = "基地考勤月报表列交叉分面")
    public ApiResult<BaseOperatingAttMonthliesFacetsResult> monthlyFacets(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) Boolean hasException,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_MONTHLIES,
                query.monthlyFacets(baseId, year, month, groupId, hasException,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), BaseOperatingAttMonthliesFacetsResult::new));
    }

    @GetMapping("/monthly")
    @Operation(summary = "基地单人月考勤明细")
    public ApiResult<BaseOperatingAttMonthlyResult> monthly(
            @RequestParam(required = false) Long baseId,
            @RequestParam String employeeId,
            @RequestParam String year,
            @RequestParam String month) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ATT_MONTHLY,
                query.monthlyDetail(baseId, employeeId, year, month),
                roles.current(), BaseOperatingAttMonthlyResult::new));
    }
}
