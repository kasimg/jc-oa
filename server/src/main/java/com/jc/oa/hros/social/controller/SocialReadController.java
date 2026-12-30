package com.jc.oa.hros.social.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.social.SocialConstants;
import com.jc.oa.hros.social.dto.SocialRecordsReadResult;
import com.jc.oa.hros.social.service.SocialQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 社保公积金域读端点: GET /api/social/records 与 /records/facets 经 {@link ReadGate} 出壳,
 * 共享表头筛选、三态排序、交叉分面及组织数据范围隔离。
 */
@Tag(name = "社保公积金-查询", description = "缴纳记录分页读与表头分面")
@RestController
@RequestMapping("/api/social")
@RequiredArgsConstructor
public class SocialReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final SocialQueryService queryService;

    @GetMapping("/records")
    @Operation(summary = "缴纳记录分页", description = "支持表头筛选、排序及组织数据范围隔离")
    public ApiResult<SocialRecordsReadResult> records(
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String startYm,
            @RequestParam(required = false) String endYm,
            @RequestParam(required = false) String fundKind,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(SocialConstants.KEY_RECORDS,
                queryService.recordPage(employeeId, startYm, endYm, fundKind, status, keyword,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), SocialRecordsReadResult::new));
    }

    @GetMapping("/records/facets")
    @Operation(summary = "缴纳记录列交叉分面", description = "跳过 facetCol 自身条件计算联动候选项与计数, "
            + "共享主列表筛选与组织数据范围")
    public ApiResult<SocialRecordsReadResult> recordFacets(
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String startYm,
            @RequestParam(required = false) String endYm,
            @RequestParam(required = false) String fundKind,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(SocialConstants.KEY_RECORDS,
                queryService.facets(employeeId, startYm, endYm, fundKind, status, keyword,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), SocialRecordsReadResult::new));
    }
}
