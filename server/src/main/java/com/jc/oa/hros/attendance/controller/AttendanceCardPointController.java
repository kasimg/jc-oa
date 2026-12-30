package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointView;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.service.AttendanceCardPointWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 打卡地点写端点 (V144 刀1): POST /api/attendance/card-point/&lt;action&gt;。
 * 读面走 AttendanceReadController /card-points (ReadGate 轨); 门户打卡选择复用同读端点。
 */
@Tag(name = "考勤-打卡地点", description = "新增/编辑打卡地点 (名称/地址/范围米/经纬度) 与删除")
@RestController
@RequestMapping("/api/attendance/card-point")
@RequiredArgsConstructor
public class AttendanceCardPointController {

    private final AttendanceCardPointWriteService writeService;

    @RequiresPoint(AttendanceConstants.CARD_POINT_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑打卡地点", description = "id 空 = 新增; 名称唯一 (ATT-1053); "
            + "经纬度小数闸 + 范围 1~10000 米 (ATT-1061)")
    public ApiResult<AttendanceCardPointView> save(@Valid @RequestBody AttendanceCardPointSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(AttendanceConstants.CARD_POINT_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除打卡地点", description = "查无 ATT-1052; 流水引用列留旧 id 展示位 (台账语义); 逻辑删")
    public ApiResult<Void> delete(@Valid @RequestBody AttendanceIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
