package com.jc.oa.hros.payroll.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollArchiveGridFacetsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollArchivesReadResult;
import com.jc.oa.hros.payroll.dto.PayrollItemsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollMonthliesReadResult;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyGridReadResult;
import com.jc.oa.hros.payroll.dto.PayrollOpLogsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchesReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSettlementsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchesReadResult;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.dto.PayrollTemplatesReadResult;
import com.jc.oa.hros.payroll.service.PayrollArchiveGridTableQueryService;
import com.jc.oa.hros.payroll.service.PayrollArchiveTableQueryService;
import com.jc.oa.hros.payroll.service.PayrollConfigTableQueryService;
import com.jc.oa.hros.payroll.service.PayrollMonthlyTableQueryService;
import com.jc.oa.hros.payroll.service.support.PayrollTableSqlSupport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 薪酬域 (普通区 + 保密区) 表头交叉分面懒加载读端点, 经 {@link ReadGate} 出壳并共享区/范围隔离。
 */
@Tag(name = "薪酬-表头分面查询", description = "普通区与保密区薪酬列表按列懒加载交叉分面")
@RestController
@RequestMapping({"/api/payroll", "/api/payroll-confidential"})
@RequiredArgsConstructor
public class PayrollTableFacetsReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PayrollConfigTableQueryService configQuery;
    private final PayrollMonthlyTableQueryService monthlyQuery;
    private final PayrollArchiveTableQueryService archiveQuery;
    private final PayrollArchiveGridTableQueryService archiveGridQuery;

    @GetMapping("/items/facets")
    @Operation(summary = "工资项目列分面")
    public ApiResult<PayrollItemsReadResult> itemsFacets(PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_ITEMS,
                configQuery.itemsFacets(PayrollConstants.KEY_ITEMS, q.colFilters(), facetCol, facetKw, limit),
                roles.current(), PayrollItemsReadResult::new));
    }

    @GetMapping("/templates/facets")
    @Operation(summary = "计薪模板列分面")
    public ApiResult<PayrollTemplatesReadResult> templatesFacets(PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_TEMPLATES,
                configQuery.templatesFacets(PayrollConstants.KEY_TEMPLATES, q.keyword(),
                        q.colFilters(), facetCol, facetKw, limit),
                roles.current(), PayrollTemplatesReadResult::new));
    }

    @GetMapping("/monthlies/facets")
    @Operation(summary = "月度计薪单列交叉分面")
    public ApiResult<PayrollMonthliesReadResult> monthliesFacets(PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_MONTHLIES,
                monthlyQuery.monthliesFacets(PayrollConstants.KEY_MONTHLIES, q, facetCol, facetKw, limit),
                roles.current(), PayrollMonthliesReadResult::new));
    }

    @GetMapping("/monthly-grid/facets")
    @Operation(summary = "月度计薪整表网格列交叉分面")
    public ApiResult<PayrollMonthlyGridReadResult> monthlyGridFacets(PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_MONTHLY_GRID,
                monthlyQuery.monthlyGridFacets(PayrollConstants.KEY_MONTHLY_GRID,
                        OrgIdUtils.parseOrNull(q.groupId()), PayrollTableSqlSupport.intOrNull(q.year()),
                        PayrollTableSqlSupport.intOrNull(q.month()), q.colFilters(), facetCol, facetKw, limit),
                roles.current(), PayrollMonthlyGridReadResult::new));
    }

    @GetMapping("/archives/facets")
    @Operation(summary = "薪资档案列交叉分面")
    public ApiResult<PayrollArchivesReadResult> archivesFacets(PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_ARCHIVES,
                archiveQuery.archivesFacets(PayrollConstants.KEY_ARCHIVES, q.keyword(),
                        q.colFilters(), facetCol, facetKw, limit),
                roles.current(), PayrollArchivesReadResult::new));
    }

    @GetMapping("/archive-grid/facets")
    @Operation(summary = "薪资档案基准值网格列交叉分面")
    public ApiResult<PayrollArchiveGridFacetsReadResult> archiveGridFacets(PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_ARCHIVE_GRID,
                archiveGridQuery.archiveGridFacets(PayrollConstants.KEY_ARCHIVE_GRID,
                        OrgIdUtils.parseOrNull(q.groupId()), PayrollTableSqlSupport.intOrNull(q.year()),
                        PayrollTableSqlSupport.intOrNull(q.month()), q.keyword(),
                        OrgIdUtils.parseOrNull(q.departmentId()), q.colFilters(), facetCol, facetKw, limit),
                roles.current(), PayrollArchiveGridFacetsReadResult::new));
    }

    @GetMapping("/settlements/facets")
    @Operation(summary = "离职结算列交叉分面")
    public ApiResult<PayrollSettlementsReadResult> settlementsFacets(PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_SETTLEMENTS,
                archiveQuery.settlementsFacets(PayrollConstants.KEY_SETTLEMENTS, q.keyword(),
                        q.colFilters(), facetCol, facetKw, limit),
                roles.current(), PayrollSettlementsReadResult::new));
    }

    @GetMapping("/pay-batches/facets")
    @Operation(summary = "发放批次列交叉分面")
    public ApiResult<PayrollPayBatchesReadResult> payBatchesFacets(PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_PAY_BATCHES,
                configQuery.payBatchesFacets(PayrollConstants.KEY_PAY_BATCHES,
                        q.year(), q.month(), q.status(), q.colFilters(), facetCol, facetKw, limit),
                roles.current(), PayrollPayBatchesReadResult::new));
    }

    @GetMapping("/slip-batches/facets")
    @Operation(summary = "电子工资条批列交叉分面")
    public ApiResult<PayrollSlipBatchesReadResult> slipBatchesFacets(PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_SLIP_BATCHES,
                configQuery.slipBatchesFacets(PayrollConstants.KEY_SLIP_BATCHES,
                        q.year(), q.month(), q.status(), q.colFilters(), facetCol, facetKw, limit),
                roles.current(), PayrollSlipBatchesReadResult::new));
    }

    @GetMapping("/op-logs/facets")
    @Operation(summary = "薪酬操作记录列交叉分面")
    public ApiResult<PayrollOpLogsReadResult> opLogsFacets(PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_OP_LOGS,
                configQuery.opLogsFacets(PayrollConstants.KEY_OP_LOGS, q.module(),
                        q.colFilters(), facetCol, facetKw, limit),
                roles.current(), PayrollOpLogsReadResult::new));
    }
}
