package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.PositionRelationReadResult;
import com.jc.oa.hros.org.service.OrgPositionRelationQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 岗位汇报关系读端点: GET /api/org/position/relation?id=, 经 ReadGate 出壳
 * {rows, hiddenColumns} (读键 orgPositions, 与岗位列表同权)。
 */
@Tag(name = "组织架构-岗位", description = "岗位汇报关系 (读)")
@RestController
@RequestMapping("/api/org/position")
@RequiredArgsConstructor
public class OrgPositionRelationReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final OrgPositionRelationQueryService queryService;

    @GetMapping("/relation")
    @Operation(summary = "岗位汇报关系", description = "原站 job_title/relation/info?id=; "
            + "父岗/子岗数组来自同一张关系边表, 另回文本快照列")
    public ApiResult<PositionRelationReadResult> relation(
            @RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_POSITIONS,
                queryService.info(id), roles.current(), PositionRelationReadResult::new));
    }
}
