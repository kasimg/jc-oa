package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BasePortalAttMonthlyOverrideRequest;
import com.jc.oa.baseoperating.dto.BasePortalAttMonthlySealRequest;
import com.jc.oa.baseoperating.dto.BasePortalAttMonthlyUnsealRequest;
import com.jc.oa.baseoperating.dto.BasePortalAttendanceMonthlyResult;
import com.jc.oa.baseoperating.dto.BasePortalScheduleBatchTemplateRequest;
import com.jc.oa.baseoperating.dto.BasePortalScheduleCellRequest;
import com.jc.oa.baseoperating.dto.BasePortalSchedulesResult;
import com.jc.oa.baseoperating.service.BasePortalAttendanceMonthlyWriteService;
import com.jc.oa.baseoperating.service.BasePortalSchedulingWriteService;
import com.jc.oa.baseoperating.service.BasePortalSchedulingWriteService.BatchSaveView;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地门户排班管理与出勤时间月报控制器（06 号工单 / ADR 0031）。
 */
@Tag(name = "基地门户-排班与出勤月报", description = "隐式基地考勤组底座下的极简排班、出勤时间月报改判留痕与月度封账/反封账")
@RestController
@RequestMapping("/api/base-portal")
@RequiredArgsConstructor
public class BasePortalSchedulingController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BasePortalSchedulingWriteService schedulingService;
    private final BasePortalAttendanceMonthlyWriteService monthlyService;

    @GetMapping("/schedules")
    @Operation(summary = "获取基地极简排班网格", description = "按 (zone=2, base_id) 隔离返回当月排班数据")
    public ApiResult<BasePortalSchedulesResult> schedules(
            @RequestParam Long baseId,
            @RequestParam String ym) {
        List<Object> rows = List.copyOf(schedulingService.listSchedules(baseId, ym));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_SCHEDULES, rows,
                roles.current(), BasePortalSchedulesResult::new));
    }

    @PostMapping("/schedules/batch-template")
    @RequiresPoint({
        BaseOperatingConstants.POINT_PAYROLL,
        BaseOperatingConstants.POINT_ATTENDANCE_SCHEDULE_EDIT
    })
    @Operation(summary = "一键铺排本月排班", description = "仅基地负责人/人事可操作；已封账月份硬拦截")
    public ApiResult<BatchSaveView> batchTemplate(@Valid @RequestBody BasePortalScheduleBatchTemplateRequest req) {
        return ApiResult.ok(schedulingService.batchApplyTemplate(req));
    }

    @PostMapping("/schedules/cell")
    @RequiresPoint({
        BaseOperatingConstants.POINT_PAYROLL,
        BaseOperatingConstants.POINT_ATTENDANCE_SCHEDULE_EDIT
    })
    @Operation(summary = "单日调班", description = "仅基地负责人/人事可操作；已封账月份硬拦截")
    public ApiResult<Void> saveScheduleCell(@Valid @RequestBody BasePortalScheduleCellRequest req) {
        schedulingService.saveCell(req);
        return ApiResult.ok(null);
    }

    @GetMapping("/attendance-monthly")
    @Operation(summary = "获取基地出勤时间月报", description = "隐式基地考勤组承载封账状态，独立于审批状态返回 6 色出勤底色")
    public ApiResult<BasePortalAttendanceMonthlyResult> attendanceMonthly(
            @RequestParam Long baseId,
            @RequestParam String ym) {
        List<Object> rows = List.copyOf(monthlyService.listMonthly(baseId, ym));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_ATTENDANCE_MONTHLY, rows,
                roles.current(), BasePortalAttendanceMonthlyResult::new));
    }

    @PostMapping("/attendance-monthly/override")
    @RequiresPoint({
        BaseOperatingConstants.POINT_PAYROLL,
        BaseOperatingConstants.POINT_ATTENDANCE_ADJUST_EDIT
    })
    @Operation(summary = "单格修改出勤情况（改判留痕）", description = "必填改判原因；绝不反写任务工时与任务产量/绩效")
    public ApiResult<Void> override(@Valid @RequestBody BasePortalAttMonthlyOverrideRequest req) {
        monthlyService.saveOverride(req);
        return ApiResult.ok(null);
    }

    @PostMapping("/attendance-monthly/seal")
    @RequiresPoint({
        BaseOperatingConstants.POINT_PAYROLL,
        BaseOperatingConstants.POINT_ATTENDANCE_ADJUST_EDIT
    })
    @Operation(summary = "月度考勤封账", description = "委托隐式基地考勤组写入 hros_att_group_month 封账快照")
    public ApiResult<Void> seal(@Valid @RequestBody BasePortalAttMonthlySealRequest req) {
        monthlyService.sealMonth(req);
        return ApiResult.ok(null);
    }

    @PostMapping("/attendance-monthly/unseal")
    @RequiresPoint({
        BaseOperatingConstants.POINT_PAYROLL,
        BaseOperatingConstants.POINT_ATTENDANCE_ADJUST_EDIT
    })
    @Operation(summary = "月度考勤反封账", description = "必填反封账原因留痕")
    public ApiResult<Void> unseal(@Valid @RequestBody BasePortalAttMonthlyUnsealRequest req) {
        monthlyService.unsealMonth(req);
        return ApiResult.ok(null);
    }
}
