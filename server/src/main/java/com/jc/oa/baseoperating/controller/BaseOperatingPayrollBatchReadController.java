package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollPayBatchResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollPayBatchesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollPayCandidatesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollSlipBatchResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollSlipBatchesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollSlipCandidatesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollSlipFeedbacksResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollSlipStatsResult;
import com.jc.oa.baseoperating.service.BaseOperatingPayrollBatchQueryService;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地经营-电子工资条批与工资发放批读端点 (ticket 09):
 * 独立路由 /api/base-operating/payroll/**, 严守 ReadGate 与核算/出纳拆权。
 */
@Tag(name = "基地经营-基地薪酬批次读", description = "电子工资条批 / 工资发放批 / 建批候选 / 反馈统计")
@RestController
@RequestMapping("/api/base-operating/payroll")
@RequiredArgsConstructor
public class BaseOperatingPayrollBatchReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseOperatingPayrollBatchQueryService query;

    @GetMapping("/slip-batches")
    @Operation(summary = "基地电子工资条批分页")
    public ApiResult<BaseOperatingPayrollSlipBatchesResult> slipBatches(
            @RequestParam(required = false) Long baseId,
            PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_SLIP_BATCHES,
                query.slipBatches(baseId, q, page, size),
                roles.current(), BaseOperatingPayrollSlipBatchesResult::new));
    }

    @GetMapping("/slip-batch/detail")
    @Operation(summary = "基地电子工资条批详情")
    public ApiResult<BaseOperatingPayrollSlipBatchResult> slipBatchDetail(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_SLIP_BATCH,
                query.slipBatchDetail(baseId, id),
                roles.current(), BaseOperatingPayrollSlipBatchResult::new));
    }

    @GetMapping("/slip-batch/candidates")
    @Operation(summary = "基地电子工资条批可选人员（跨考勤组+按当前封账版本防重）")
    public ApiResult<BaseOperatingPayrollSlipCandidatesResult> slipCandidates(
            @RequestParam(required = false) Long baseId,
            @RequestParam int year,
            @RequestParam int month,
            @RequestParam(required = false) String groupId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_SLIP_CANDIDATES,
                query.slipCandidates(baseId, year, month, groupId),
                roles.current(), BaseOperatingPayrollSlipCandidatesResult::new));
    }

    @GetMapping("/slip-feedbacks")
    @Operation(summary = "基地电子工资条异议反馈台账")
    public ApiResult<BaseOperatingPayrollSlipFeedbacksResult> slipFeedbacks(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String handled) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_SLIP_FEEDBACKS,
                query.slipFeedbacks(baseId, year, employeeId, handled),
                roles.current(), BaseOperatingPayrollSlipFeedbacksResult::new));
    }

    @GetMapping("/slip-stats")
    @Operation(summary = "基地电子工资条年度月度统计")
    public ApiResult<BaseOperatingPayrollSlipStatsResult> slipStats(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String year) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_SLIP_STATS,
                query.slipStats(baseId, year),
                roles.current(), BaseOperatingPayrollSlipStatsResult::new));
    }

    @GetMapping("/pay-batches")
    @Operation(summary = "基地工资发放批分页（核算与出纳只读共用）")
    public ApiResult<BaseOperatingPayrollPayBatchesResult> payBatches(
            @RequestParam(required = false) Long baseId,
            PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_PAY_BATCHES,
                query.payBatches(baseId, q, page, size),
                roles.current(), BaseOperatingPayrollPayBatchesResult::new));
    }

    @GetMapping("/pay-batch/detail")
    @Operation(summary = "基地工资发放批详情（核算与出纳只读共用）")
    public ApiResult<BaseOperatingPayrollPayBatchResult> payBatchDetail(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_PAY_BATCH,
                query.payBatchDetail(baseId, id),
                roles.current(), BaseOperatingPayrollPayBatchResult::new));
    }

    @GetMapping("/pay-batch/candidates")
    @Operation(summary = "基地工资发放批可选人员（跨考勤组+同月硬限1次防重）")
    public ApiResult<BaseOperatingPayrollPayCandidatesResult> payCandidates(
            @RequestParam(required = false) Long baseId,
            @RequestParam int year,
            @RequestParam int month,
            @RequestParam(required = false) String groupId) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_PAY_CANDIDATES,
                query.payCandidates(baseId, year, month, groupId),
                roles.current(), BaseOperatingPayrollPayCandidatesResult::new));
    }
}
