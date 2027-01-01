package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendancePlanRunRequest;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleImportView;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulePlanSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleSetRequest;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleTemplateRequest;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleTemplateView;
import com.jc.oa.hros.attendance.service.AttendanceScheduleImportWriteService;
import com.jc.oa.hros.attendance.service.AttendanceScheduleImportTemplateService;
import com.jc.oa.hros.attendance.service.AttendanceScheduleWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 排班写端点 (V148 刀4): 手动设班/清班 + 周期计划 upsert/删除/铺排执行。
 * 读面走 AttendanceReadController /schedules 与 /schedule-plans。
 */
@Tag(name = "考勤-排班", description = "排班矩阵 (手动设班/清班) + 周期排班计划 (upsert/铺排)")
@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceScheduleController {

    private final AttendanceScheduleWriteService writeService;
    private final AttendanceScheduleImportWriteService importService;
    private final AttendanceScheduleImportTemplateService templateService;

    @RequiresPoint(AttendanceConstants.SCHEDULE_EDIT_POINT)
    @PostMapping("/schedule/set")
    @Operation(summary = "手动设班/清班", description = "单日或区间; shiftId 空 = 清班; "
            + "组闸: 排班制组 (ATT-1077); 幂等 upsert (source=1)")
    public ApiResult<Integer> set(@Valid @RequestBody AttendanceScheduleSetRequest req) {
        return ApiResult.ok(writeService.setSchedule(req));
    }

    @RequiresPoint(AttendanceConstants.SCHEDULE_EDIT_POINT)
    @PostMapping(value = "/schedule/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "排班 Excel 矩阵导入", description = "当前选中排班制组 + 当前显示周期(上月末~本月20); "
            + "整批全量校验, 任一错误整批不写入并返回逐行错误; 空白格=清空当日排班; source=5")
    public ApiResult<AttendanceScheduleImportView> importSchedule(
            @RequestParam("groupId") String groupId,
            @RequestParam("month") String month,
            @RequestParam("file") MultipartFile file) {
        return ApiResult.ok(importService.importSchedule(groupId, month, file));
    }

    @RequiresPoint(AttendanceConstants.SCHEDULE_EDIT_POINT)
    @PostMapping("/schedule/import-template")
    @Operation(summary = "排班导入模板下载", description = "当前排班制组在册在职员工姓名/账号 + "
            + "当前显示周期(上月21~本月20)日期列, 格留空")
    public ApiResult<AttendanceScheduleTemplateView> importTemplate(
            @Valid @RequestBody AttendanceScheduleTemplateRequest req) {
        return ApiResult.ok(templateService.template(req));
    }

    @RequiresPoint(AttendanceConstants.SCHEDULE_EDIT_POINT)
    @PostMapping("/schedule-plan/save")
    @Operation(summary = "周期计划 upsert", description = "挂排班制组; 序列 7 位闸 (ATT-1076); "
            + "同组多计划并存")
    public ApiResult<Long> savePlan(@Valid @RequestBody AttendanceSchedulePlanSaveRequest req) {
        return ApiResult.ok(writeService.savePlan(req));
    }

    @RequiresPoint(AttendanceConstants.SCHEDULE_EDIT_POINT)
    @PostMapping("/schedule-plan/delete")
    @Operation(summary = "删除周期计划", description = "软删; 已铺排矩阵行不回滚 (物化语义)")
    public ApiResult<Void> deletePlan(@Valid @RequestBody AttendancePlanRunRequest req) {
        writeService.deletePlan(req.id());
        return ApiResult.ok(null);
    }

    @RequiresPoint(AttendanceConstants.SCHEDULE_EDIT_POINT)
    @PostMapping("/schedule-plan/run")
    @Operation(summary = "铺排执行", description = "启用计划×组在册成员, 自生效周起铺 weeks 周 "
            + "(1~8 缺省 2, source=2, 重铺覆盖); 返回物化格数")
    public ApiResult<Integer> run(@Valid @RequestBody AttendancePlanRunRequest req) {
        return ApiResult.ok(writeService.runPlan(req));
    }
}
