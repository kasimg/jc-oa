package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceBatchSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceView;
import com.jc.oa.hros.attendance.service.AttendanceLeaveBalanceWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 假期余额写端点: POST /api/attendance/leave-balance/&lt;action&gt; —— 只维护「授予额度」
 * (半派生模型 V113〔自研定案〕: 已用/剩余不落表, 读端点派生自已批请假单, 无审批回写双写链);
 * HTTP 恒 200, 业务失败走 envelope code (ATT-1xxx)。
 */
@Tag(name = "考勤-假期余额", description = "授予额度新增/编辑 (员工×假种×年度) 与删除")
@RestController
@RequestMapping("/api/attendance/leave-balance")
@RequiredArgsConstructor
public class AttendanceLeaveBalanceController {

    private final AttendanceLeaveBalanceWriteService writeService;

    @RequiresPoint(AttendanceConstants.BALANCE_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑额度", description = "id 空 = 新增; 员工×假种×年度未删行内唯一 "
            + "(ATT-1042, 编辑排除自身); 员工在册 ATT-1010 / 假种 1~4 ATT-1038 / 年度 ATT-1035 / "
            + "授予 0~366 整天 ATT-1039; 回显含派生 used/remaining (与读端点同源 FIFO 口径)")
    public ApiResult<AttendanceLeaveBalanceView> save(
            @Valid @RequestBody AttendanceLeaveBalanceSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(AttendanceConstants.BALANCE_EDIT_POINT)
    @PostMapping("/save-batch")
    @Operation(summary = "批量分配额度", description = "多选员工共用假种/年度/授予天数/备注; "
            + "同一事务, 任一员工已有行 (ATT-1042) 则整批回滚; 员工在册 ATT-1010 / 年度 ATT-1035 / "
            + "授予 0~366 ATT-1039")
    public ApiResult<Void> saveBatch(
            @Valid @RequestBody AttendanceLeaveBalanceBatchSaveRequest req) {
        writeService.saveBatch(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(AttendanceConstants.BALANCE_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除额度行", description = "查无 ATT-1041; 逻辑删 (不影响派生已用 —— 已用恒随已批假单浮动)")
    public ApiResult<Void> delete(@Valid @RequestBody AttendanceIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
