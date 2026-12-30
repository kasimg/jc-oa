package com.jc.oa.hros.contract.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.contract.ContractConstants;
import com.jc.oa.hros.contract.dto.ContractCompaniesReadResult;
import com.jc.oa.hros.contract.dto.ContractNeedTerminateReadResult;
import com.jc.oa.hros.contract.dto.ContractNotSignedReadResult;
import com.jc.oa.hros.contract.dto.ContractRecordsReadResult;
import com.jc.oa.hros.contract.dto.ContractStatsReadResult;
import com.jc.oa.hros.contract.dto.ContractTypesReadResult;
import com.jc.oa.hros.contract.dto.ContractsReadResult;
import com.jc.oa.hros.contract.service.PersonnelContractQueryService;
import com.jc.oa.hros.contract.service.PersonnelContractRosterQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 合同管理族读端点: 类型字典 / 签约主体 / 已签台账 / 签订记录 / 未签员工 /
 * 待解除员工 (全部分页读支持表头筛选、三态排序与交叉分面) / 概况五计数。
 */
@Tag(name = "人事-合同", description = "合同台账与签订情况")
@RestController
@RequestMapping("/api/personnel/contract")
@RequiredArgsConstructor
public class ContractReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PersonnelContractQueryService queryService;
    private final PersonnelContractRosterQueryService rosterQueryService;

    @GetMapping("/types")
    @Operation(summary = "合同类型字典", description = "usedOnly=1 只回启用项; 按排序号")
    public ApiResult<ContractTypesReadResult> types(@RequestParam(required = false) String usedOnly) {
        return ApiResult.ok(gate.page(ContractConstants.KEY_TYPES,
                queryService.types(ContractConstants.FLAG_TRUE.equals(usedOnly)),
                roles.current(), ContractTypesReadResult::new));
    }

    @GetMapping("/companies")
    @Operation(summary = "签约主体列表", description = "按 id 升序全量回面")
    public ApiResult<ContractCompaniesReadResult> companies() {
        return ApiResult.ok(gate.page(ContractConstants.KEY_COMPANIES,
                queryService.companies(), roles.current(), ContractCompaniesReadResult::new));
    }

    @GetMapping("/signed")
    @Operation(summary = "已签台账", description = "支持表头筛选/排序、expiring=1 30天到期窗与组织数据范围")
    public ApiResult<ContractsReadResult> signed(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String typeId,
            @RequestParam(required = false) String companyId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String expiring,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(ContractConstants.KEY_SIGNED,
                queryService.signedPage(keyword, typeId, companyId, status, expiring, employeeId,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), ContractsReadResult::new));
    }

    @GetMapping("/signed/facets")
    @Operation(summary = "已签台账列交叉分面")
    public ApiResult<ContractsReadResult> signedFacets(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String typeId,
            @RequestParam(required = false) String companyId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String expiring,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(ContractConstants.KEY_SIGNED,
                queryService.signedFacets(keyword, typeId, companyId, status, expiring, employeeId,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), ContractsReadResult::new));
    }

    @GetMapping("/records")
    @Operation(summary = "签订记录", description = "全部状态历史; 支持表头筛选/排序与组织数据范围")
    public ApiResult<ContractRecordsReadResult> records(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String typeId,
            @RequestParam(required = false) String companyId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String expiring,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(ContractConstants.KEY_RECORDS,
                queryService.recordPage(keyword, typeId, companyId, status, expiring, employeeId,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), ContractRecordsReadResult::new));
    }

    @GetMapping("/records/facets")
    @Operation(summary = "签订记录列交叉分面")
    public ApiResult<ContractRecordsReadResult> recordFacets(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String typeId,
            @RequestParam(required = false) String companyId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String expiring,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(ContractConstants.KEY_RECORDS,
                queryService.recordFacets(keyword, typeId, companyId, status, expiring, employeeId,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), ContractRecordsReadResult::new));
    }

    @GetMapping("/not-signed")
    @Operation(summary = "未签员工", description = "支持表头筛选/排序与组织数据范围")
    public ApiResult<ContractNotSignedReadResult> notSigned(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(ContractConstants.KEY_NOT_SIGNED,
                rosterQueryService.notSignedPage(keyword, colFilters, sortKey, sortDir, page, size),
                roles.current(), ContractNotSignedReadResult::new));
    }

    @GetMapping("/not-signed/facets")
    @Operation(summary = "未签员工列交叉分面")
    public ApiResult<ContractNotSignedReadResult> notSignedFacets(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(ContractConstants.KEY_NOT_SIGNED,
                rosterQueryService.notSignedFacets(keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), ContractNotSignedReadResult::new));
    }

    @GetMapping("/need-terminate")
    @Operation(summary = "待解除员工", description = "支持表头筛选/排序与组织数据范围")
    public ApiResult<ContractNeedTerminateReadResult> needTerminate(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(ContractConstants.KEY_NEED_TERMINATE,
                rosterQueryService.needTerminatePage(keyword, colFilters, sortKey, sortDir,
                        page, size),
                roles.current(), ContractNeedTerminateReadResult::new));
    }

    @GetMapping("/need-terminate/facets")
    @Operation(summary = "待解除员工列交叉分面")
    public ApiResult<ContractNeedTerminateReadResult> needTerminateFacets(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(ContractConstants.KEY_NEED_TERMINATE,
                rosterQueryService.needTerminateFacets(keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), ContractNeedTerminateReadResult::new));
    }

    @GetMapping("/stats")
    @Operation(summary = "合同概况", description = "到期/未签/未续/异常/本月新签 五计数")
    public ApiResult<ContractStatsReadResult> stats() {
        return ApiResult.ok(gate.page(ContractConstants.KEY_STATS,
                queryService.stats(), roles.current(), ContractStatsReadResult::new));
    }
}
