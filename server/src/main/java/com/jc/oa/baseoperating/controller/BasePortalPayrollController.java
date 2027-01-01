package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BasePortalPayrollManualBaseSalaryRequest;
import com.jc.oa.baseoperating.dto.BasePortalPayrollResult;
import com.jc.oa.baseoperating.dto.BasePortalPayrollSealRequest;
import com.jc.oa.baseoperating.dto.BasePortalPayrollUnsealRequest;
import com.jc.oa.baseoperating.dto.BasePortalPerfRuleBatchRequest;
import com.jc.oa.baseoperating.dto.BasePortalPerfRulesResult;
import com.jc.oa.baseoperating.service.BasePortalPayrollWriteService;
import com.jc.oa.baseoperating.service.BasePortalPerfRuleWriteService;
import com.jc.oa.baseoperating.service.BasePortalPerfRuleWriteService.BatchSaveResult;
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
 * 基地门户绩效规则与月度计薪单控制器（07 号工单 / ADR 0031）。
 */
@Tag(name = "基地门户-绩效规则与月度计薪", description = "绩效规则批量维护重算、自然月计薪单、手动基本工资与封账/反封账硬冻结")
@RestController
@RequestMapping("/api/base-portal")
@RequiredArgsConstructor
public class BasePortalPayrollController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BasePortalPerfRuleWriteService perfRuleService;
    private final BasePortalPayrollWriteService payrollService;

    @GetMapping("/perf-rules/batch")
    @Operation(summary = "获取绩效规则列表", description = "按 基地 × 执行计价明细 返回当前规则配置与推迟补入状态")
    public ApiResult<BasePortalPerfRulesResult> perfRules(@RequestParam Long baseId) {
        List<Object> rows = List.copyOf(perfRuleService.listRules(baseId));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_PERF_RULES, rows,
                roles.current(), BasePortalPerfRulesResult::new));
    }

    @PostMapping("/perf-rules/batch")
    @RequiresPoint({BaseOperatingConstants.POINT_PAYROLL})
    @Operation(summary = "批量维护绩效规则", description = "保存后递增版本号，并仅重算未封账月份绩效")
    public ApiResult<BatchSaveResult> savePerfRulesBatch(
            @Valid @RequestBody BasePortalPerfRuleBatchRequest req) {
        return ApiResult.ok(perfRuleService.batchSave(req));
    }

    @GetMapping("/payroll")
    @Operation(summary = "获取自然月计薪单", description = "返回当月计薪行、封账状态、电子工资条批与发薪批联动状态")
    public ApiResult<BasePortalPayrollResult> payroll(
            @RequestParam Long baseId,
            @RequestParam String ym) {
        List<Object> rows = List.copyOf(payrollService.listPayroll(baseId, ym));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_PAYROLL, rows,
                roles.current(), BasePortalPayrollResult::new));
    }

    @PostMapping("/payroll/seal")
    @RequiresPoint({BaseOperatingConstants.POINT_PAYROLL})
    @Operation(summary = "月度计薪封账", description = "封账后当月已审出勤与产量同步硬冻结")
    public ApiResult<Void> seal(@Valid @RequestBody BasePortalPayrollSealRequest req) {
        payrollService.sealPayroll(req);
        return ApiResult.ok(null);
    }

    @PostMapping("/payroll/unseal")
    @RequiresPoint({BaseOperatingConstants.POINT_PAYROLL})
    @Operation(summary = "月度计薪反封账", description = "仅未入发薪批前允许反封账，必填原因留痕")
    public ApiResult<Void> unseal(@Valid @RequestBody BasePortalPayrollUnsealRequest req) {
        payrollService.unsealPayroll(req);
        return ApiResult.ok(null);
    }

    @PostMapping("/payroll/manual-base-salary")
    @RequiresPoint({BaseOperatingConstants.POINT_PAYROLL})
    @Operation(summary = "初期手动填写基本工资", description = "未封账月份允许修改；已封账月份硬冻结拒绝写入")
    public ApiResult<Void> manualBaseSalary(
            @Valid @RequestBody BasePortalPayrollManualBaseSalaryRequest req) {
        payrollService.saveManualBaseSalary(req);
        return ApiResult.ok(null);
    }
}
