package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceMemberBindRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMemberBindResult;
import com.jc.oa.hros.attendance.dto.AttendanceGroupDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceMemberUnbindRequest;
import com.jc.oa.hros.attendance.service.AttendanceMemberWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考勤组成员写端点: 细粒度挂/摘组 (POST /api/attendance/member/&lt;action&gt;);
 * HTTP 恒 200, 业务失败走 envelope code (ATT-1xxx)。
 * 换组须先从原组显式摘除 (ATT-1011, 自研收紧口径); 不影响组 scope 快照列 (成员真值单源 member 表)。
 */
@Tag(name = "考勤-成员", description = "考勤组成员挂组/摘组")
@RestController
@RequestMapping("/api/attendance/member")
@RequiredArgsConstructor
public class AttendanceMemberController {

    private final AttendanceMemberWriteService writeService;

    @RequiresPoint(AttendanceConstants.MEMBER_EDIT_POINT)
    @PostMapping("/bind")
    @Operation(summary = "挂组", description = "员工存在 (ATT-1010) + 未挂他组 (ATT-1011); "
            + "本组已有幂等跳过; skipBound=true 改跳过他组成员并回执 skipped 名单 (部门批量口径); "
            + "回执组详情+未挂名单")
    public ApiResult<AttendanceMemberBindResult> bind(@Valid @RequestBody AttendanceMemberBindRequest req) {
        return ApiResult.ok(writeService.bind(req));
    }

    @RequiresPoint(AttendanceConstants.MEMBER_EDIT_POINT)
    @PostMapping("/unbind")
    @Operation(summary = "摘组", description = "任一员工不在本组整次拒绝 (ATT-1012); 逐人软删; 回显组详情")
    public ApiResult<AttendanceGroupDetailView> unbind(
            @Valid @RequestBody AttendanceMemberUnbindRequest req) {
        return ApiResult.ok(writeService.unbind(req));
    }
}
