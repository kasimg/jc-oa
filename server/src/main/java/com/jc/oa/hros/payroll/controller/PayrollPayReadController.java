package com.jc.oa.hros.payroll.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchReadResult;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchesReadResult;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.service.PayrollConfigTableQueryService;
import com.jc.oa.hros.payroll.service.PayrollPayQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工资发放读端点 (刀6 V155; B9b 唯一读轨): GET /api/payroll/pay-batches | /pay-batch 经
 * {@link ReadGate} 过闸出壳 {rows, hiddenColumns}; 读键 readAcl=["*"] scope=all。
 */
@Tag(name = "薪酬-工资发放查询", description = "发放批次分页 + 批详情 (批行明细+发放统计) 读 (刀6)")
@RestController
@RequestMapping({"/api/payroll", "/api/payroll-confidential"})
@RequiredArgsConstructor
public class PayrollPayReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PayrollPayQueryService payQueryService;
    private final PayrollConfigTableQueryService configTableQuery;

    @GetMapping("/pay-batches")
    @Operation(summary = "发放批次分页", description = "year/month/status 等值过滤 (非法值同未筛选); "
            + "id 倒序; 行含人数与实发合计")
    public ApiResult<PayrollPayBatchesReadResult> payBatches(
            PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_PAY_BATCHES,
                configTableQuery.payBatches(PayrollConstants.KEY_PAY_BATCHES, q.year(), q.month(),
                        q.status(), q.colFilters(), q.sortKey(), q.sortDir(), page, size),
                roles.current(), PayrollPayBatchesReadResult::new));
    }

    @GetMapping("/pay-batch")
    @Operation(summary = "发放批详情", description = "批行明细 (员工/卡号/银行/三金额) + 发放统计 "
            + "(本次发放/剩余待发放/总计薪); 查无 SAL-1081")
    public ApiResult<PayrollPayBatchReadResult> payBatch(@RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_PAY_BATCH,
                payQueryService.batchDetail(OrgIdUtils.parseOrNull(id)),
                roles.current(), PayrollPayBatchReadResult::new));
    }
}
