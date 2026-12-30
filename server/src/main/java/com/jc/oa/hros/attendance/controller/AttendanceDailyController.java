package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceDailyRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceRecalcView;
import com.jc.oa.hros.attendance.service.AttendanceDailyWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 日汇总重算写端点 (考勤域核心引擎): POST /api/attendance/daily/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (ATT-1xxx)。
 * 固定班制单段班规则 (迟到/早退分钟 + 状态优先级 + 已批请假单只读冲抵), 同步重算区间上限 92 天 (ATT-1032)。
 */
@Tag(name = "考勤-日结", description = "单人区间/组维度日汇总重算")
@RestController
@RequestMapping("/api/attendance/daily")
@RequiredArgsConstructor
public class AttendanceDailyController {

    private final AttendanceDailyWriteService writeService;

    @RequiresPoint(AttendanceConstants.DAILY_RECALC_POINT)
    @PostMapping("/recalc")
    @Operation(summary = "单人区间重算", description = "员工须在册 (ATT-1010) 且已挂组 (ATT-1033); "
            + "日期 yyyy-MM-dd (ATT-1030), 止早于起 ATT-1031, 跨度 >92 天 ATT-1032; 非工作日清行, 未来日跳过")
    public ApiResult<AttendanceRecalcView> recalc(@Valid @RequestBody AttendanceDailyRecalcRequest req) {
        return ApiResult.ok(writeService.recalcEmployee(req));
    }

    @RequiresPoint(AttendanceConstants.DAILY_RECALC_POINT)
    @PostMapping("/recalc-group")
    @Operation(summary = "组维度批量重算", description = "employeeIds 空 = 全组在册, 传值 = 组内子集 (非本组 ATT-1012); "
            + "停用组同样可重算; 区间上限同单人 (ATT-1032)")
    public ApiResult<AttendanceRecalcView> recalcGroup(
            @Valid @RequestBody AttendanceGroupRecalcRequest req) {
        return ApiResult.ok(writeService.recalcGroup(req));
    }
}
