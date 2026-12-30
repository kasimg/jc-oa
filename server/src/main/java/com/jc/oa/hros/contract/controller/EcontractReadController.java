package com.jc.oa.hros.contract.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.contract.EcontractConstants;
import com.jc.oa.hros.contract.dto.EcontractsReadResult;
import com.jc.oa.hros.contract.service.EcontractQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 电子合同域读端点: GET /api/econtract/contracts 与 /contracts/facets 经 {@link ReadGate} 出壳,
 * 共享表头筛选、三态排序、交叉分面及组织数据范围隔离。
 */
@Tag(name = "电子合同-查询", description = "合同台账分页读与表头分面")
@RestController
@RequestMapping("/api/econtract")
@RequiredArgsConstructor
public class EcontractReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final EcontractQueryService queryService;

    @GetMapping("/contracts")
    @Operation(summary = "合同台账分页", description = "支持表头筛选、排序及组织数据范围隔离")
    public ApiResult<EcontractsReadResult> contracts(
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String contractType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(EcontractConstants.KEY_CONTRACTS,
                queryService.contractPage(employeeId, contractType, status, keyword,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), EcontractsReadResult::new));
    }

    @GetMapping("/contracts/facets")
    @Operation(summary = "合同台账列交叉分面", description = "跳过 facetCol 自身条件计算联动候选项与计数, "
            + "共享主列表筛选与组织数据范围")
    public ApiResult<EcontractsReadResult> contractFacets(
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String contractType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(EcontractConstants.KEY_CONTRACTS,
                queryService.facets(employeeId, contractType, status, keyword,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), EcontractsReadResult::new));
    }
}
