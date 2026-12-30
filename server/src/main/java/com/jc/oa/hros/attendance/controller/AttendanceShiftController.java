package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.dto.AttendanceShiftSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceShiftView;
import com.jc.oa.hros.attendance.service.AttendanceShiftWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 班次库写端点 (V144 刀1): POST /api/attendance/shift/&lt;action&gt;。
 * 读面走 AttendanceReadController /shifts (ReadGate 轨)。
 */
@Tag(name = "考勤-班次库", description = "新增/编辑班次 (多段上下班/休息段/半天切分/可打卡时段/宽限) 与删除")
@RestController
@RequestMapping("/api/attendance/shift")
@RequiredArgsConstructor
public class AttendanceShiftController {

    private final AttendanceShiftWriteService writeService;

    @RequiresPoint(AttendanceConstants.SHIFT_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑班次", description = "id 空 = 新增; 名称唯一 (ATT-1045); 类型闸 (ATT-1047); "
            + "段成对且依序不重叠 (ATT-1003/1004); 工时服务端折算 (ATT-1048); 宽限 0~120 (ATT-1063)")
    public ApiResult<AttendanceShiftView> save(@Valid @RequestBody AttendanceShiftSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(AttendanceConstants.SHIFT_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除班次", description = "仍被考勤组挂接不可删 (ATT-1046, 先改组挂接); 逻辑删")
    public ApiResult<Void> delete(@Valid @RequestBody AttendanceIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
