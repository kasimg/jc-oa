package com.jc.oa.hros.adminass.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.adminass.AdminAssetConstants;
import com.jc.oa.hros.adminass.dto.AdminAssetsReadResult;
import com.jc.oa.hros.adminass.service.AdminAssetQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 行政管理域读端点: GET /api/adminasset/assets 与 /assets/facets 经 {@link ReadGate} 出壳,
 * 共享表头筛选、三态排序、交叉分面及组织数据范围隔离。
 */
@Tag(name = "行政管理-查询", description = "资产台账分页读与表头分面")
@RestController
@RequestMapping("/api/adminasset")
@RequiredArgsConstructor
public class AdminAssetReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final AdminAssetQueryService queryService;

    @GetMapping("/assets")
    @Operation(summary = "资产台账分页", description = "支持表头筛选、排序及组织数据范围隔离")
    public ApiResult<AdminAssetsReadResult> assets(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(AdminAssetConstants.KEY_ASSETS,
                queryService.assetPage(category, status, keyword, colFilters, sortKey, sortDir,
                        page, size),
                roles.current(), AdminAssetsReadResult::new));
    }

    @GetMapping("/assets/facets")
    @Operation(summary = "资产台账列交叉分面", description = "跳过 facetCol 自身条件计算联动候选项与计数, "
            + "共享主列表筛选与组织数据范围")
    public ApiResult<AdminAssetsReadResult> assetFacets(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(AdminAssetConstants.KEY_ASSETS,
                queryService.facets(category, status, keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), AdminAssetsReadResult::new));
    }
}
