package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.BatchFormalizeRequest;
import com.jc.oa.hros.personnel.dto.ConfirmEntryRequest;
import com.jc.oa.hros.personnel.dto.EmployeeSaveRequest;
import com.jc.oa.hros.personnel.dto.EmployeeView;
import com.jc.oa.hros.personnel.dto.FlowBatchResultView;
import com.jc.oa.hros.personnel.dto.FormalApplyRequest;
import com.jc.oa.hros.personnel.dto.FormalizeRequest;
import com.jc.oa.hros.personnel.dto.PersonnelIdRequest;
import com.jc.oa.hros.personnel.dto.ProbationAdjustRequest;
import com.jc.oa.hros.personnel.service.PersonnelEmployeeUpdateWriteService;
import com.jc.oa.hros.personnel.service.PersonnelEmployeeWriteService;
import com.jc.oa.hros.personnel.service.PersonnelFormalWriteService;
import com.jc.oa.hros.personnel.service.PersonnelLifecycleWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 员工主档写端点: 动作式 POST /api/personnel/employee/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (PER-1xxx)。
 */
@Tag(name = "人事-员工主档", description = "建档/编辑/确认入职/转正/删除")
@RestController
@RequestMapping("/api/personnel/employee")
@RequiredArgsConstructor
public class PersonnelEmployeeController {

    private final PersonnelEmployeeWriteService writeService;
    private final PersonnelFormalWriteService formalWriteService;
    private final PersonnelEmployeeUpdateWriteService updateWriteService;
    private final PersonnelLifecycleWriteService lifecycleWriteService;

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑员工", description = "id 空 = 新增 (状态落 -1 未填写); "
            + "工号未删行内唯一; 姓名/性别枚举/试用期区间校验对齐探测口径; 状态列不随 save 变")
    public ApiResult<EmployeeView> save(@Valid @RequestBody EmployeeSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PutMapping("/update")
    @Operation(summary = "员工全量编辑", description = "原站 update/ 口径: 只写请求里出现的键, "
            + "空值清空; work_status/formal_dt/派生键忽略; field_* 动态键落自定义值表")
    public ApiResult<EmployeeView> update(@RequestBody Map<String, Object> body) {
        return ApiResult.ok(updateWriteService.update(body));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/confirm-entry")
    @Operation(summary = "确认入职", description = "-1 → 1 试用 (probation>0) 或 2 正式 (probation=0); "
            + "未来入职日期显式报错 PER-1006 (有意偏离原站静默 no-op)")
    public ApiResult<EmployeeView> confirmEntry(@Valid @RequestBody ConfirmEntryRequest req) {
        return ApiResult.ok(writeService.confirmEntry(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/formalize")
    @Operation(summary = "转正", description = "1 → 2; 日期空 = 当天, 支持提前/延后转正")
    public ApiResult<EmployeeView> formalize(@Valid @RequestBody FormalizeRequest req) {
        return ApiResult.ok(formalWriteService.formalize(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/batch-formalize")
    @Operation(summary = "批量转正", description = "逐条容错: 仅试用期可转, 其余行返回逐行错误; 日期空 = 当天")
    public ApiResult<FlowBatchResultView> batchFormalize(
            @Valid @RequestBody BatchFormalizeRequest req) {
        return ApiResult.ok(formalWriteService.batchFormalize(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/formal-apply")
    @Operation(summary = "发起转正审批", description = "建待确认转正单 + 同事务建转正审批单 (form_type=2); "
            + "员工保持试用, 审批通过不回写状态 (纯展示不闸), HR 确认转正时待确认单就地升为已确认; "
            + "在途待确认单唯一 (PER-1109)")
    public ApiResult<EmployeeView> formalApply(@Valid @RequestBody FormalApplyRequest req) {
        return ApiResult.ok(formalWriteService.formalApply(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/probation-adjust")
    @Operation(summary = "调整转正日期", description = "改试用期月数重算应转正日 (0~6); 仅试用期员工可调")
    public ApiResult<EmployeeView> adjustProbation(@Valid @RequestBody ProbationAdjustRequest req) {
        return ApiResult.ok(formalWriteService.adjustProbation(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除员工", description = "任意在职状态可删 (对齐原站回收站体系); "
            + "落回收站快照 + 人事动态, 30 天内可还原, 到期由日巡物理清")
    public ApiResult<Void> delete(@Valid @RequestBody PersonnelIdRequest req) {
        lifecycleWriteService.delete(req);
        return ApiResult.ok(null);
    }
}
