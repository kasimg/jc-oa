package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollArchiveGridFacetsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollArchivesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollItemsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollMonthliesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollMonthlyGridResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollOpLogsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollPayBatchesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollPerfRulesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollSlipBatchesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollTemplatesResult;
import com.jc.oa.baseoperating.service.BaseOperatingPayrollBatchQueryService;
import com.jc.oa.baseoperating.service.BaseOperatingPayrollQueryService;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地经营-基地薪酬表头交叉分面懒加载读端点, 共享单基地访问范围与区隔离。
 */
@Tag(name = "基地经营-基地薪酬表头分面", description = "基地薪酬各列表按列懒加载交叉分面")
@RestController
@RequestMapping("/api/base-operating/payroll")
@RequiredArgsConstructor
public class BaseOperatingPayrollFacetsReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseOperatingPayrollQueryService query;
    private final BaseOperatingPayrollBatchQueryService batchQuery;

    @GetMapping("/items/facets")
    @Operation(summary = "基地薪资项目列分面")
    public ApiResult<BaseOperatingPayrollItemsResult> itemsFacets(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_ITEMS,
                query.itemsFacets(baseId, q, facetCol, facetKw, limit),
                roles.current(), BaseOperatingPayrollItemsResult::new));
    }

    @GetMapping("/templates/facets")
    @Operation(summary = "基地计薪模板列分面")
    public ApiResult<BaseOperatingPayrollTemplatesResult> templatesFacets(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_TEMPLATES,
                query.templatesFacets(baseId, q, facetCol, facetKw, limit),
                roles.current(), BaseOperatingPayrollTemplatesResult::new));
    }

    @GetMapping("/archives/facets")
    @Operation(summary = "基地个人定薪花名册列交叉分面")
    public ApiResult<BaseOperatingPayrollArchivesResult> archivesFacets(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_ARCHIVES,
                query.archivesFacets(baseId, q, facetCol, facetKw, limit),
                roles.current(), BaseOperatingPayrollArchivesResult::new));
    }

    @GetMapping("/archive-grid/facets")
    @Operation(summary = "基地个人定薪基准值表格列交叉分面")
    public ApiResult<BaseOperatingPayrollArchiveGridFacetsResult> archiveGridFacets(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_ARCHIVE_GRID,
                query.archiveGridFacets(baseId, q.groupId(), intOrNull(q.year()), intOrNull(q.month()),
                        q, facetCol, facetKw, limit),
                roles.current(), BaseOperatingPayrollArchiveGridFacetsResult::new));
    }

    @GetMapping("/monthlies/facets")
    @Operation(summary = "基地月度计薪单列交叉分面")
    public ApiResult<BaseOperatingPayrollMonthliesResult> monthliesFacets(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLIES,
                query.monthliesFacets(baseId, q, facetCol, facetKw, limit),
                roles.current(), BaseOperatingPayrollMonthliesResult::new));
    }

    @GetMapping("/monthly-grid/facets")
    @Operation(summary = "基地月度计薪整表网格列交叉分面")
    public ApiResult<BaseOperatingPayrollMonthlyGridResult> monthlyGridFacets(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLY_GRID,
                query.monthlyGridFacets(baseId, q.groupId(), intOrNull(q.year()), intOrNull(q.month()),
                        q, facetCol, facetKw, limit),
                roles.current(), BaseOperatingPayrollMonthlyGridResult::new));
    }

    @GetMapping("/op-logs/facets")
    @Operation(summary = "基地薪酬操作日志列交叉分面")
    public ApiResult<BaseOperatingPayrollOpLogsResult> opLogsFacets(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_OP_LOGS,
                query.opLogsFacets(baseId, q, facetCol, facetKw, limit),
                roles.current(), BaseOperatingPayrollOpLogsResult::new));
    }

    @GetMapping("/perf-rules/facets")
    @Operation(summary = "基地项目绩效规则列交叉分面")
    public ApiResult<BaseOperatingPayrollPerfRulesResult> perfRulesFacets(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_PERF_RULES,
                query.perfRulesFacets(baseId, q, facetCol, facetKw, limit),
                roles.current(), BaseOperatingPayrollPerfRulesResult::new));
    }

    @GetMapping("/slip-batches/facets")
    @Operation(summary = "基地电子工资条批列交叉分面")
    public ApiResult<BaseOperatingPayrollSlipBatchesResult> slipBatchesFacets(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_SLIP_BATCHES,
                batchQuery.slipBatchesFacets(baseId, q, facetCol, facetKw, limit),
                roles.current(), BaseOperatingPayrollSlipBatchesResult::new));
    }

    @GetMapping("/pay-batches/facets")
    @Operation(summary = "基地工资发放批列交叉分面（核算与出纳只读共用）")
    public ApiResult<BaseOperatingPayrollPayBatchesResult> payBatchesFacets(
            @RequestParam(required = false) Long baseId, PayrollTableQueryParams q,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PAYROLL_PAY_BATCHES,
                batchQuery.payBatchesFacets(baseId, q, facetCol, facetKw, limit),
                roles.current(), BaseOperatingPayrollPayBatchesResult::new));
    }

    private static Integer intOrNull(String raw) {
        Long v = OrgIdUtils.parseOrNull(raw);
        return v == null ? null : v.intValue();
    }
}
