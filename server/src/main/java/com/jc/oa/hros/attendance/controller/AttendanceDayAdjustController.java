package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceAdjustConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceDayAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceDayShiftRequest;
import com.jc.oa.hros.attendance.enums.AttendanceAdjustValueEnum;
import com.jc.oa.hros.attendance.service.AttendanceDayAdjustWriteService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 日级调整写端点 (刀 E, 设计定案 21⑥): 状态层 /daily-adjust/set (唯一写口 adjustDay,
 * 四闸) + 排班层 /day-shift/set (setDayShift manual 通道)。审批回写 handler 未来照 Facade
 * javadoc 分流表直调 Facade (source=approval), 不经 HTTP。读面走 AttendanceReadController
 * /matrix 与 /daily-adjust/logs。
 */
@Tag(name = "考勤-日级调整", description = "人×日矩阵状态层调整 (adjustDay) + 排班层设班 (setDayShift)")
@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceDayAdjustController {

    private final AttendanceDayAdjustWriteService writeService;

    @RequiresPoint(AttendanceAdjustConstants.ADJUST_EDIT_POINT)
    @PostMapping("/daily-adjust/set")
    @Operation(summary = "状态层日调整", description = "值域: 1出差/2外出/3免计正常/4缺勤 "
            + "(请假类不走调整, ATT-1096); 理由必填 ATT-1097; 员工当前组该月已封账拒 ATT-1082; "
            + "落行后该人该日自动重算 + 月报聚合刷新")
    public ApiResult<Void> adjustDay(@Valid @RequestBody AttendanceDayAdjustRequest req) {
        AttendanceAdjustValueEnum value = AttendanceAdjustValueEnum.ofCode(req.value());
        if (value == null) {
            throw AttendanceErrorCode.ADJUST_DAY_VALUE_INVALID.of(req.value());
        }
        writeService.adjustDay(OrgIdUtils.parseOrNull(req.employeeId()), requireDate(req.date()),
                value, req.reason(), AttendanceAdjustConstants.ADJUST_SOURCE_MANUAL);
        return ApiResult.ok(null);
    }

    @RequiresPoint(AttendanceConstants.SCHEDULE_EDIT_POINT)
    @PostMapping("/day-shift/set")
    @Operation(summary = "排班层单日设班/清班", description = "shiftId 空 = 清班; 组闸排班制 "
            + "ATT-1077; 员工当前组该月已封账拒 ATT-1082; manual 通道走手动设班 (source=1)")
    public ApiResult<Void> setDayShift(@Valid @RequestBody AttendanceDayShiftRequest req) {
        writeService.setDayShift(OrgIdUtils.parseOrNull(req.employeeId()), requireDate(req.date()),
                OrgIdUtils.parseOrNull(req.shiftId()), AttendanceAdjustConstants.SOURCE_MANUAL);
        return ApiResult.ok(null);
    }

    /** 日期严闸 (解析失败 ATT-1030 带原值) */
    private static LocalDate requireDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw AttendanceErrorCode.DATE_INVALID.of(OaTexts.text(raw));
        }
        return date;
    }
}
