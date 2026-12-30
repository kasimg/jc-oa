package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.OrgPositionFacetsReadResult;
import com.jc.oa.hros.org.service.OrgPositionQueryService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 岗位列表列交叉分面读端点: GET /api/org/positions/facets, 经 ReadGate 出壳
 * {rows, hiddenColumns} (读键 orgPositions, 与岗位列表同权)。
 */
@Tag(name = "组织架构-岗位", description = "岗位列表列交叉分面 (读)")
@RestController
@RequestMapping("/api/org")
@RequiredArgsConstructor
public class OrgPositionFacetReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final OrgPositionQueryService positionQueryService;

    @GetMapping("/positions/facets")
    @Operation(summary = "岗位列表列交叉分面", description = "跳过 facetCol 自身条件计算联动候选项与命中数, "
            + "共享顶栏关键词与部门/类别范围, limit 默认并封顶 200")
    public ApiResult<OrgPositionFacetsReadResult> positionFacets(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_POSITIONS,
                positionQueryService.facets(keyword, OrgIdUtils.parseOrNull(categoryId),
                        OrgIdUtils.parseOrNull(departmentId), colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), OrgPositionFacetsReadResult::new));
    }
}
