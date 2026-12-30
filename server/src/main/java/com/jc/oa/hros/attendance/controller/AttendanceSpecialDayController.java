package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSpecialDaySaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSpecialDayView;
import com.jc.oa.hros.attendance.service.AttendanceSpecialDayWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 组级特殊日期写端点 (V144 刀1): POST /api/attendance/group/special/&lt;action&gt;。
 * 读面走 AttendanceReadController /group/special-days?groupId= (ReadGate 轨);
 * 权限点复用考勤组编辑点 (特殊日期是组规则的一部分)。
 */
@Tag(name = "考勤-组特殊日期", description = "组级无需打卡/需打卡日 维护; 判定优先级高于全局节假日")
@RestController
@RequestMapping("/api/attendance/group/special")
@RequiredArgsConstructor
public class AttendanceSpecialDayController {

    private final AttendanceSpecialDayWriteService writeService;

    @RequiresPoint(AttendanceConstants.GROUP_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑组特殊日期", description = "id 空 = 新增; 组存在闸 (ATT-1001); "
            + "组×日期唯一 (ATT-1058); 类型 1无需打卡/2需打卡 (ATT-1062)")
    public ApiResult<AttendanceSpecialDayView> save(@Valid @RequestBody AttendanceSpecialDaySaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(AttendanceConstants.GROUP_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除组特殊日期", description = "查无 ATT-1059; 逻辑删")
    public ApiResult<Void> delete(@Valid @RequestBody AttendanceIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
