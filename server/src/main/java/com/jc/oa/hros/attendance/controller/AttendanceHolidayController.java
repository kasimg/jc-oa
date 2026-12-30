package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceHolidaySaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceHolidayView;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.service.AttendanceHolidayWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 全局节假日写端点 (V144 刀1): POST /api/attendance/holiday/&lt;action&gt;。
 * 读面走 AttendanceReadController /holidays?year= (ReadGate 轨)。
 */
@Tag(name = "考勤-节假日", description = "新增/编辑全局节假日 (1休/2班) 与删除; 日结引擎统一引用")
@RestController
@RequestMapping("/api/attendance/holiday")
@RequiredArgsConstructor
public class AttendanceHolidayController {

    private final AttendanceHolidayWriteService writeService;

    @RequiresPoint(AttendanceConstants.HOLIDAY_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑节假日", description = "id 空 = 新增; 日期未删行内唯一 (ATT-1056, 编辑排除自身); "
            + "类型 1休/2班 (ATT-1062)")
    public ApiResult<AttendanceHolidayView> save(@Valid @RequestBody AttendanceHolidaySaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(AttendanceConstants.HOLIDAY_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除节假日", description = "查无 ATT-1057; 逻辑删")
    public ApiResult<Void> delete(@Valid @RequestBody AttendanceIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
