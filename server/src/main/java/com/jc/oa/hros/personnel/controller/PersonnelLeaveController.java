package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.BatchLeaveRequest;
import com.jc.oa.hros.personnel.dto.FlowBatchResultView;
import com.jc.oa.hros.personnel.dto.LeaveApplyRequest;
import com.jc.oa.hros.personnel.dto.LeaveCancelRequest;
import com.jc.oa.hros.personnel.dto.LeaveRevokeRequest;
import com.jc.oa.hros.personnel.dto.LeaveUpdateRequest;
import com.jc.oa.hros.personnel.dto.LeaveView;
import com.jc.oa.hros.personnel.dto.PersonnelIdRequest;
import com.jc.oa.hros.personnel.service.PersonnelLeaveValidator;
import com.jc.oa.hros.personnel.service.PersonnelLeaveWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 离职单写端点: 申请/确认/撤销/放弃/批量五口 (状态机 1/2 → 3 → 4);
 * HTTP 恒 200, 业务失败走 envelope code (PER-1xxx)。
 */
@Tag(name = "人事-离职", description = "离职申请、确认、撤销与批量离职")
@RestController
@RequestMapping("/api/personnel/leave")
@RequiredArgsConstructor
public class PersonnelLeaveController {

    private final PersonnelLeaveWriteService writeService;
    private final PersonnelLeaveValidator leaveValidator;

    @RequiresPoint(PersonnelConstants.LEAVE_EDIT_POINT)
    @PostMapping("/apply")
    @Operation(summary = "发起离职", description = "人事入口只给被动五类 (2~6) 且原因类别必填 (刀⑤ D30); "
            + "未来离职日期放行挂「待离职」; 员工 1/2 → 3; 主动离职须由本人从审批中心发起")
    public ApiResult<LeaveView> apply(@Valid @RequestBody LeaveApplyRequest req) {
        leaveValidator.checkHrApply(req);
        return ApiResult.ok(writeService.apply(req));
    }

    @RequiresPoint(PersonnelConstants.LEAVE_EDIT_POINT)
    @PostMapping("/update")
    @Operation(summary = "调整离职信息", description = "仅待确认单可改 (已确认/已撤销拒绝); "
            + "类型/原因枚举与日期闸同发起离职; 不触状态机")
    public ApiResult<LeaveView> update(@Valid @RequestBody LeaveUpdateRequest req) {
        return ApiResult.ok(writeService.update(req));
    }

    @RequiresPoint(PersonnelConstants.LEAVE_EDIT_POINT)
    @PostMapping("/confirm")
    @Operation(summary = "确认离职", description = "离职日到点后确认: 员工 3 → 4; "
            + "未到日期 = PER-1026 显式报错 (日期到点也会由日巡自动转出)")
    public ApiResult<LeaveView> confirm(@Valid @RequestBody PersonnelIdRequest req) {
        return ApiResult.ok(writeService.confirm(req));
    }

    @RequiresPoint(PersonnelConstants.LEAVE_EDIT_POINT)
    @PostMapping("/revoke")
    @Operation(summary = "撤销离职", description = "原站 leave_revoke 口径: 入参为员工 id + "
            + "目标在职态 (1 试用 / 2 正式); 待确认离职单置已撤销")
    public ApiResult<LeaveView> revoke(@Valid @RequestBody LeaveRevokeRequest req) {
        return ApiResult.ok(writeService.revoke(req));
    }

    @RequiresPoint(PersonnelConstants.LEAVE_EDIT_POINT)
    @PostMapping("/cancel")
    @Operation(summary = "放弃离职", description = "原站 cancel_leave 口径: 回到发起前状态 "
            + "(before_status), 待确认单置已撤销")
    public ApiResult<LeaveView> cancel(@Valid @RequestBody LeaveCancelRequest req) {
        return ApiResult.ok(writeService.cancel(req));
    }

    @RequiresPoint(PersonnelConstants.LEAVE_EDIT_POINT)
    @PostMapping("/batch")
    @Operation(summary = "批量离职", description = "多人共用一条离职模型; 逐条容错返回错误行; "
            + "同人事入口只许被动五类 (刀⑤ D30)")
    public ApiResult<FlowBatchResultView> batch(@Valid @RequestBody BatchLeaveRequest req) {
        leaveValidator.checkHrPassiveType(req.leaveType());
        return ApiResult.ok(writeService.batch(req));
    }
}
