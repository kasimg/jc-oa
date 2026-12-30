package com.jc.oa.hros.payroll.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchesReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipFeedbacksReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipStatsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.service.PayrollConfigTableQueryService;
import com.jc.oa.hros.payroll.service.PayrollSlipQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.jc.oa.hros.org.util.OrgIdUtils;

/**
 * 工资条读端点 (刀8 V157; B9b 唯一读轨): GET /api/payroll/slip-batches | /slip-batch |
 * /slip-feedbacks | /slip-stats 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns}。
 */
@Tag(name = "薪酬-电子工资条查询", description = "批分页/批详情/反馈台账/发放统计读 (刀8)")
@RestController
@RequestMapping({"/api/payroll", "/api/payroll-confidential"})
@RequiredArgsConstructor
public class PayrollSlipReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PayrollSlipQueryService slipQueryService;
    private final PayrollConfigTableQueryService configTableQuery;

    @GetMapping("/slip-batches")
    @Operation(summary = "工资条批分页", description = "year/month/status 等值过滤 (非法值同未筛选); "
            + "id 倒序; 行含批行数与确认/异议计数")
    public ApiResult<PayrollSlipBatchesReadResult> slipBatches(
            PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_SLIP_BATCHES,
                configTableQuery.slipBatches(PayrollConstants.KEY_SLIP_BATCHES, q.year(), q.month(),
                        q.status(), q.colFilters(), q.sortKey(), q.sortDir(), page, size),
                roles.current(), PayrollSlipBatchesReadResult::new));
    }

    @GetMapping("/slip-batch")
    @Operation(summary = "工资条批详情", description = "批行明细 (员工/三金额/确认状态词面) + "
            + "确认统计 (已确认/有异议/未确认 + 实发合计); 查无 SAL-1086")
    public ApiResult<PayrollSlipBatchReadResult> slipBatch(@RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_SLIP_BATCH,
                slipQueryService.batchDetail(OrgIdUtils.parseOrNull(id)),
                roles.current(), PayrollSlipBatchReadResult::new));
    }

    @GetMapping("/slip-feedbacks")
    @Operation(summary = "反馈台账", description = "跨已发送批的异议行投影 (批年月/员工/异议内容/处理态); "
            + "year/employeeId/handled 过滤 (非法值同未筛选); 行 id 倒序")
    public ApiResult<PayrollSlipFeedbacksReadResult> slipFeedbacks(
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String handled) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_SLIP_FEEDBACKS,
                slipQueryService.feedbacks(year, employeeId, handled),
                roles.current(), PayrollSlipFeedbacksReadResult::new));
    }

    @GetMapping("/slip-stats")
    @Operation(summary = "发放统计", description = "指定年逐月计数 (批数/发放人数/已确认/有异议/未确认; "
            + "口径 = 已发送批; 无批月份不出行)")
    public ApiResult<PayrollSlipStatsReadResult> slipStats(@RequestParam(required = false) String year) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_SLIP_STATS,
                slipQueryService.stats(year), roles.current(), PayrollSlipStatsReadResult::new));
    }
}
