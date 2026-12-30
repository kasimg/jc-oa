package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceGroupCardPointsSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.service.AttendanceGroupWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考勤组写端点: POST /api/attendance/group/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (ATT-1xxx)。
 * 一期不支持跨天班/排班/弹性/卡方式 (固定班制单段班, 原站绑任何卡方式即 500, 见 AttendanceErrorCode 类注释)。
 */
@Tag(name = "考勤-考勤组", description = "新增/编辑考勤组 (含成员物化)、适用打卡点窄更新与删除")
@RestController
@RequestMapping("/api/attendance/group")
@RequiredArgsConstructor
public class AttendanceGroupController {

    private final AttendanceGroupWriteService writeService;

    @RequiresPoint(AttendanceConstants.GROUP_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑考勤组", description = "id 空 = 新增; 组名未删行内唯一 (ATT-1002); "
            + "时刻 HH:mm 闸 (ATT-1003)/跨天拒 (ATT-1004)/休息段成对 (ATT-1005)/工作日 1~7 (ATT-1006); "
            + "成员 = 指定员工 ∪ 部门在册展开, 目标含他组员工整次拒 (ATT-1011)")
    public ApiResult<AttendanceGroupDetailView> save(@Valid @RequestBody AttendanceGroupSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(AttendanceConstants.GROUP_EDIT_POINT)
    @PostMapping("/card-points")
    @Operation(summary = "组适用打卡点窄更新 (V298)", description = "只改 card_point_ids 一列, 不触碰成员/scope 快照 "
            + "(走 group/save 全量回传会按旧快照差集误摘 member/bind 挂入的成员); "
            + "空集 = 跟随全局全量; 查无 ATT-1001 (id 非数字同折查无); 点 id 非数字 ATT-1007")
    public ApiResult<Void> saveCardPoints(@Valid @RequestBody AttendanceGroupCardPointsSaveRequest req) {
        writeService.saveCardPoints(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(AttendanceConstants.GROUP_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除考勤组", description = "仍有在册成员不可删 (ATT-1013, 先清空成员); 逻辑删")
    public ApiResult<Void> delete(@Valid @RequestBody AttendanceIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
