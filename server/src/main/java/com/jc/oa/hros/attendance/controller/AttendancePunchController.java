package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendancePunchRecordRequest;
import com.jc.oa.hros.attendance.dto.AttendancePunchView;
import com.jc.oa.hros.attendance.service.AttendancePunchWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 打卡写端点 (一期唯一来源 = 模拟手工补录, 硬件/WiFi/定位/拍照卡全部排除):
 * POST /api/attendance/punch/record; HTTP 恒 200, 业务失败走 envelope code (ATT-1xxx)。
 */
@Tag(name = "考勤-打卡", description = "模拟补录打卡流水")
@RestController
@RequestMapping("/api/attendance/punch")
@RequiredArgsConstructor
public class AttendancePunchController {

    private final AttendancePunchWriteService writeService;

    @RequiresPoint(AttendanceConstants.PUNCH_EDIT_POINT)
    @PostMapping("/record")
    @Operation(summary = "补录打卡", description = "类型 1上班/2下班 (ATT-1021); punchedAt 空 = 服务端当前时刻, "
            + "传值须 yyyy-MM-dd HH:mm:ss (ATT-1022); 同员工同刻重复卡显式拒 (ATT-1020); 允许先打卡后挂组")
    public ApiResult<AttendancePunchView> record(@Valid @RequestBody AttendancePunchRecordRequest req) {
        return ApiResult.ok(writeService.record(req));
    }
}
