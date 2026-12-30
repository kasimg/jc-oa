package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingMonthlyExportRequest;
import com.jc.oa.baseoperating.service.BaseOperatingAttendanceWriteService;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.dto.AttendanceDayAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceDayShiftRequest;
import com.jc.oa.hros.attendance.dto.AttendanceExportView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthSealRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthUnsealRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMemberBindRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMemberBindResult;
import com.jc.oa.hros.attendance.dto.AttendanceMemberUnbindRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyConfirmRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyGroupRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyRecalcView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.dto.AttendancePlanRunRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulePlanSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleSetRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地经营-考勤写端点（ticket 02）：
 * 写接口统一挂 baseoperating.payroll，导出挂 baseoperating.view / baseoperating.payroll，
 * 并由服务端严格校验基地访问范围与记录基地归属。
 */
@Tag(name = "基地经营-考勤写", description = "基地考勤组 / 排班 / 手动调班改判 / 人事代确认 / 整组封账与导出")
@RestController
@RequestMapping("/api/base-operating/attendance")
@RequiredArgsConstructor
public class BaseOperatingAttendanceWriteController {

    private final BaseOperatingAttendanceWriteService writeService;

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/group/save")
    @Operation(summary = "新增/编辑基地考勤组（纯净单基地）")
    public ApiResult<AttendanceGroupDetailView> saveGroup(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceGroupSaveRequest req) {
        return ApiResult.ok(writeService.saveGroup(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/group/delete")
    @Operation(summary = "删除基地考勤组")
    public ApiResult<Void> deleteGroup(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceIdRequest req) {
        writeService.deleteGroup(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/member/bind")
    @Operation(summary = "基地考勤组挂入成员（严禁混入总部/保密区/他基地）")
    public ApiResult<AttendanceMemberBindResult> bindMembers(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceMemberBindRequest req) {
        return ApiResult.ok(writeService.bindMembers(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/member/unbind")
    @Operation(summary = "基地考勤组摘除成员")
    public ApiResult<AttendanceGroupDetailView> unbindMember(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceMemberUnbindRequest req) {
        return ApiResult.ok(writeService.unbindMember(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/schedule/set")
    @Operation(summary = "基地手动排班/清班")
    public ApiResult<Integer> setSchedule(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceScheduleSetRequest req) {
        return ApiResult.ok(writeService.setSchedule(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/schedule-plan/save")
    @Operation(summary = "保存基地周期排班计划")
    public ApiResult<Long> savePlan(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceSchedulePlanSaveRequest req) {
        return ApiResult.ok(writeService.savePlan(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/schedule-plan/delete")
    @Operation(summary = "删除基地周期排班计划")
    public ApiResult<Void> deletePlan(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceIdRequest req) {
        writeService.deletePlan(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/schedule-plan/run")
    @Operation(summary = "执行基地周期排班铺排")
    public ApiResult<Integer> runPlan(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendancePlanRunRequest req) {
        return ApiResult.ok(writeService.runPlan(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/daily-adjust/set")
    @Operation(summary = "基地手动考勤改判（状态层留痕）")
    public ApiResult<Void> adjustDay(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceDayAdjustRequest req) {
        writeService.adjustDay(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/day-shift/set")
    @Operation(summary = "基地手动单日调班")
    public ApiResult<Void> setDayShift(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceDayShiftRequest req) {
        writeService.setDayShift(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/recalc")
    @Operation(summary = "基地单人月报重算")
    public ApiResult<AttendanceMonthlyRecalcView> recalcEmployee(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceMonthlyRecalcRequest req) {
        return ApiResult.ok(writeService.recalcEmployee(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/recalc-group")
    @Operation(summary = "基地考勤组月报重算")
    public ApiResult<AttendanceMonthlyRecalcView> recalcGroup(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceMonthlyGroupRecalcRequest req) {
        return ApiResult.ok(writeService.recalcGroup(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/confirm")
    @Operation(summary = "基地人事代确认月考勤（记录操作者）")
    public ApiResult<AttendanceMonthlyView> confirmMonthly(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceMonthlyConfirmRequest req) {
        return ApiResult.ok(writeService.confirmMonthly(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/cancel-confirm")
    @Operation(summary = "基地取消月考勤确认")
    public ApiResult<AttendanceMonthlyView> cancelConfirmMonthly(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceMonthlyConfirmRequest req) {
        return ApiResult.ok(writeService.cancelConfirmMonthly(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/adjust")
    @Operation(summary = "基地月报人事改判（留痕）")
    public ApiResult<AttendanceMonthlyView> adjustMonthly(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceMonthlyAdjustRequest req) {
        return ApiResult.ok(writeService.adjustMonthly(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/seal")
    @Operation(summary = "基地考勤组整组封账（固化 base_id 与名单快照，跳过调休清零）")
    public ApiResult<AttendanceGroupMonthView> sealGroupMonth(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceGroupMonthSealRequest req) {
        return ApiResult.ok(writeService.sealGroupMonth(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/unseal")
    @Operation(summary = "基地考勤组整组解封")
    public ApiResult<AttendanceGroupMonthView> unsealGroupMonth(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody AttendanceGroupMonthUnsealRequest req) {
        return ApiResult.ok(writeService.unsealGroupMonth(baseId, req));
    }

    @RequiresPoint({BaseOperatingConstants.POINT_VIEW, BaseOperatingConstants.POINT_PAYROLL})
    @PostMapping("/monthly/export")
    @Operation(summary = "基地考勤月报导出 xlsx（按记录基地归属鉴权）")
    public ApiResult<AttendanceExportView> exportMonthly(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BaseOperatingMonthlyExportRequest req) throws Exception {
        return ApiResult.ok(writeService.exportMonthly(baseId, req));
    }

    @RequiresPoint({BaseOperatingConstants.POINT_VIEW, BaseOperatingConstants.POINT_PAYROLL})
    @PostMapping("/monthly/export/download")
    @Operation(summary = "基地考勤导出受控下载")
    public ResponseEntity<Resource> downloadExport(
            @RequestParam(required = false) Long baseId,
            @RequestParam String path) throws Exception {
        return writeService.downloadExport(baseId, path);
    }
}
