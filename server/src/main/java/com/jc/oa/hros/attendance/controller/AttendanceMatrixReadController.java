package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceAdjustConstants;
import com.jc.oa.hros.attendance.dto.AttendanceDailyAdjustLogsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceMatrixReadResult;
import com.jc.oa.hros.attendance.service.AttendanceMatrixQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人×日考勤矩阵读端点 (刀 E, B9b 唯一读轨经 {@link ReadGate} 过闸): 矩阵 + ▲调整留痕。
 * 读键与判定配置见 AttendanceAdjustConstants / permission-policy.json。
 */
@Tag(name = "考勤-矩阵查询", description = "人×日考勤矩阵 / 日级调整留痕 (读)")
@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceMatrixReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final AttendanceMatrixQueryService matrixQueryService;

    @GetMapping("/matrix")
    @Operation(summary = "人×日考勤矩阵", description = "year/month 缺省折当月 (严闸 ATT-1035/1036); "
            + "groupId 可选; 行 = 在职员工 (数据范围裁剪同 /schedules), days = 当月逐日格 "
            + "(状态/班次锚/adjust 贴片标记), locked = 该员工该月已确认/封账 (全格锁灰)")
    public ApiResult<AttendanceMatrixReadResult> matrix(
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String groupId) {
        return ApiResult.ok(gate.page(AttendanceAdjustConstants.KEY_MATRIX,
                matrixQueryService.matrix(year, month, groupId),
                roles.current(), AttendanceMatrixReadResult::new));
    }

    @GetMapping("/daily-adjust/logs")
    @Operation(summary = "日级调整留痕", description = "某人某日调整历史 (倒序 = 最新在前, "
            + "▲历史浮层数据源); employeeId/date 必填")
    public ApiResult<AttendanceDailyAdjustLogsReadResult> dailyAdjustLogs(
            @RequestParam String employeeId, @RequestParam String date) {
        return ApiResult.ok(gate.page(AttendanceAdjustConstants.KEY_DAILY_ADJUST_LOGS,
                matrixQueryService.adjustLogs(employeeId, date),
                roles.current(), AttendanceDailyAdjustLogsReadResult::new));
    }
}
