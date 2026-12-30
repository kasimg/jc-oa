package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceSimulateCleanupRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSimulateCleanupView;
import com.jc.oa.hros.attendance.dto.AttendanceSimulateDryRunRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSimulateDryRunView;
import com.jc.oa.hros.attendance.dto.AttendanceSimulatePunchRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSimulatePunchResultView;
import com.jc.oa.hros.attendance.service.AttendanceSimulateWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 打卡模拟端点 (V218 临时功能, 择期整刀删除 —— 删除预案见 docs/归档/任务计划-打卡模拟-2026-11-05.md):
 * 预演/真打/清模拟三写动作, 恒挂 SIMULATE_POINT (管理面 admin 恒通, 不播种);
 * 全部走真实考勤链路 (闸链同管理端补录, 日结同源评估), 模拟卡带 source=7 可一键清理。
 * HTTP 恒 200, 业务失败走 envelope code (ATT-1xxx)。
 */
@Tag(name = "考勤-打卡模拟", description = "系统管理打卡模拟页签专用 (临时功能, 后续删除)")
@RestController
@RequestMapping("/api/attendance/simulate")
@RequiredArgsConstructor
public class AttendanceSimulateController {

    private final AttendanceSimulateWriteService writeService;

    @RequiresPoint(AttendanceConstants.SIMULATE_POINT)
    @PostMapping("/dry-run")
    @Operation(summary = "模拟预演 (不落库)", description = "按排班/请假联动返回「此刻打这张卡会判成什么」"
            + "与班次上下文 (名称/时段/宽限/卡窗); punchedAt 空 = 当前时刻; 未挂组出 noGroup、"
            + "休息班/非出勤日出 noShift, 两者状态列折空")
    public ApiResult<AttendanceSimulateDryRunView> dryRun(
            @Valid @RequestBody AttendanceSimulateDryRunRequest req) {
        return ApiResult.ok(writeService.dryRun(req));
    }

    @RequiresPoint(AttendanceConstants.SIMULATE_POINT)
    @PostMapping("/punch")
    @Operation(summary = "模拟真打 (source=7)", description = "闸链同管理端补录: 同刻重复 ATT-1020 / "
            + "可打卡时段 ATT-1050 / 封账月 ATT-1082; 落流水后当日日结重算, 返回流水行 + 日结行 "
            + "(未挂组/休息班日结为 null)")
    public ApiResult<AttendanceSimulatePunchResultView> punch(
            @Valid @RequestBody AttendanceSimulatePunchRequest req) {
        return ApiResult.ok(writeService.punch(req));
    }

    @RequiresPoint(AttendanceConstants.SIMULATE_POINT)
    @PostMapping("/cleanup")
    @Operation(summary = "清理模拟数据 (source=7 逻辑删)", description = "employeeId+from/to 精确清理; "
            + "只给 employeeId 清该员工全部; 都不给 = 全库清理须 confirmAll=true (ATT-1092); "
            + "清后按员工模拟卡归属日区间重算日结")
    public ApiResult<AttendanceSimulateCleanupView> cleanup(
            @Valid @RequestBody AttendanceSimulateCleanupRequest req) {
        return ApiResult.ok(writeService.cleanup(req));
    }
}
