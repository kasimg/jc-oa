package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BasePortalAttendanceBoardResult;
import com.jc.oa.baseoperating.dto.BasePortalClockInRequest;
import com.jc.oa.baseoperating.dto.BasePortalDailyEntryBatchSaveRequest;
import com.jc.oa.baseoperating.service.BasePortalAttendanceQueryService;
import com.jc.oa.baseoperating.service.BasePortalAttendanceWriteService;
import com.jc.oa.baseoperating.service.BasePortalAttendanceWriteService.BatchSaveView;
import com.jc.oa.baseoperating.service.BasePortalAttendanceWriteService.ClockInView;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地门户考勤看板、Web 打卡与三合一统一录入控制器（03 号工单）。
 */
@Tag(name = "基地门户-考勤看板与统一录入", description = "考勤看板查询、Web 端上下班打卡与每日分任务工时产量批量保存")
@RestController
@RequestMapping("/api/base-portal")
@RequiredArgsConstructor
public class BasePortalAttendanceController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BasePortalAttendanceQueryService attendanceQuery;
    private final BasePortalAttendanceWriteService attendanceWrite;

    @GetMapping("/attendance-board")
    @Operation(summary = "获取考勤看板月度数据", description = "通用月份查询，强制 (zone=2, base_id) 隔离")
    public ApiResult<BasePortalAttendanceBoardResult> board(
            @RequestParam Long baseId,
            @RequestParam String ym) {
        List<Object> rows = List.copyOf(attendanceQuery.listAttendanceBoard(baseId, ym));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_ATTENDANCE_BOARD, rows,
                roles.current(), BasePortalAttendanceBoardResult::new));
    }

    @PostMapping("/clock-in")
    @RequiresPoint({BaseOperatingConstants.POINT_ATTENDANCE_PUNCH_SELF})
    @Operation(summary = "Web 端上班/下班打卡", description = "V491 覆盖 V263 限制重新开放基地门户 Web 打卡，保留精确到秒时间戳")
    public ApiResult<ClockInView> clockIn(@Valid @RequestBody BasePortalClockInRequest req) {
        return ApiResult.ok(attendanceWrite.clockIn(req));
    }

    @PostMapping("/daily-entries/batch-save")
    @RequiresPoint({BaseOperatingConstants.POINT_ATTENDANCE_PUNCH_SELF})
    @Operation(summary = "三合一统一录入批量保存", description = "校验 0.5h 步长、单日 <=24h、审批通过只读锁、项目暂停/结束禁新增")
    public ApiResult<BatchSaveView> batchSave(@Valid @RequestBody BasePortalDailyEntryBatchSaveRequest req) {
        return ApiResult.ok(attendanceWrite.batchSaveEntries(req));
    }
}
