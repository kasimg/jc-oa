package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceAutoGrantRequest;
import com.jc.oa.hros.attendance.dto.AttendanceAutoGrantResultView;
import com.jc.oa.hros.attendance.dto.AttendanceBalanceAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceBalanceBatchAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaDeleteRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveTypeDeleteRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveTypeSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveTypeView;
import com.jc.oa.hros.attendance.service.AttendanceLeaveAutoGrantRunner;
import com.jc.oa.hros.attendance.service.AttendanceLeaveBalanceAdjustWriteService;
import com.jc.oa.hros.attendance.service.AttendanceLeaveSchemaWriteService;
import com.jc.oa.hros.attendance.service.AttendanceLeaveTypeWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 假期管理写端点 (V146): 假种字典 upsert / 假期方案 upsert / 手动调整三动作 /
 * 年假自动配给手动触发 (配给刀①), 共用 attendance.leave.manage 点。
 * 读面走 AttendanceReadController 三新键。
 */
@Tag(name = "考勤-假期管理", description = "假种字典/假期方案/手动调整 (发放·扣减·清零·设值) 与年假自动配给写面")
@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceLeaveManageController {

    private final AttendanceLeaveTypeWriteService typeWriteService;
    private final AttendanceLeaveSchemaWriteService schemaWriteService;
    private final AttendanceLeaveBalanceAdjustWriteService adjustService;
    private final AttendanceLeaveAutoGrantRunner autoGrantRunner;

    @RequiresPoint(AttendanceConstants.LEAVE_MANAGE_POINT)
    @PostMapping("/leave-type/save")
    @Operation(summary = "假种字典 upsert", description = "码位 1~14 固定 (对齐原站); 只调属性; "
            + "is_default 全局唯一; has_balance 开启后余额从零起算 (流水派生)")
    public ApiResult<AttendanceLeaveTypeView> saveType(
            @Valid @RequestBody AttendanceLeaveTypeSaveRequest req) {
        return ApiResult.ok(typeWriteService.save(req));
    }

    @RequiresPoint(AttendanceConstants.LEAVE_MANAGE_POINT)
    @PostMapping("/leave-type/delete")
    @Operation(summary = "删除假种字典行", description = "软删; 仅码位 9/10/11/12/14 可删 (ATT-1119); "
            + "有未删引用拒删并列出类别 (ATT-1120); 码位可再生")
    public ApiResult<Void> deleteType(@Valid @RequestBody AttendanceLeaveTypeDeleteRequest req) {
        typeWriteService.delete(req.code());
        return ApiResult.ok(null);
    }

    @RequiresPoint(AttendanceConstants.LEAVE_MANAGE_POINT)
    @PostMapping("/leave-schema/save")
@Operation(summary = "假期方案 upsert", description = "年假每假种一版 (ATT-1067) + 年资档 (ATT-1068) + "
            + "有效期 1/2 + 适用范围三维 (部门含下级/角色/员工, 全空=全员); 非年假同假种可多条 + "
            + "起止日期(3) + 员工多选 + 年度天数, 保存同步写入员工假期余额流水")
    public ApiResult<AttendanceLeaveSchemaView> saveSchema(
            @Valid @RequestBody AttendanceLeaveSchemaSaveRequest req) {
        return ApiResult.ok(schemaWriteService.save(req));
    }

    @RequiresPoint(AttendanceConstants.LEAVE_MANAGE_POINT)
    @PostMapping("/leave-schema/delete")
    @Operation(summary = "删除假期方案", description = "软删; 非年假方案先冲回未使用余额并写流水")
    public ApiResult<Void> deleteSchema(@Valid @RequestBody AttendanceLeaveSchemaDeleteRequest req) {
        schemaWriteService.delete(req.id());
        return ApiResult.ok(null);
    }

    @RequiresPoint(AttendanceConstants.LEAVE_MANAGE_POINT)
    @PostMapping("/leave-balance/adjust")
    @Operation(summary = "余额手动调整", description = "action 1发放/2扣减/3设为指定值/4清零; 原因必填 "
            + "(配给刀②), attachments 佐证留痕; 扣减超余拒 (ATT-1071); 全部落流水 (append-only), 授予行惰性建档")
    public ApiResult<Void> adjust(@Valid @RequestBody AttendanceBalanceAdjustRequest req) {
        adjustService.adjust(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(AttendanceConstants.LEAVE_MANAGE_POINT)
    @PostMapping("/leave-balance/adjust-batch")
    @Operation(summary = "余额批量手动调整", description = "多选员工共用动作 1发放/2扣减/3设为指定值/4清零; "
            + "同一事务, 任一员工失败 (如扣减超余 ATT-1071) 整批回滚; 原因必填")
    public ApiResult<Void> adjustBatch(@Valid @RequestBody AttendanceBalanceBatchAdjustRequest req) {
        adjustService.adjustBatch(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(AttendanceConstants.LEAVE_MANAGE_POINT)
    @PostMapping("/leave-schema/auto-grant")
    @Operation(summary = "年假自动配给 (手动触发)", description = "按年假方案年资档给在职员工配指定年度年假 "
            + "(定时任务每年 1/1 同口径); (员工,年假,年度) 已有任何来源流水即跳过 (幂等只补缺); "
            + "病假超档/首配特例/年中不配口径见 AttendanceLeaveAutoGrantRunner")
    public ApiResult<AttendanceAutoGrantResultView> autoGrant(
            @Valid @RequestBody AttendanceAutoGrantRequest req) {
        return ApiResult.ok(autoGrantRunner.grantYear(req.year()));
    }
}
