package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BasePortalInternalSettleRefResult;
import com.jc.oa.baseoperating.service.BasePortalInternalSettleService;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地门户内部结算专用只读控制器（08 号工单）：
 * 提供当月经产量审批通过的基地完成量参考聚合，复用既有 /api/base-operating/internal-settlement/* 写口与入账语义。
 */
@Tag(name = "基地门户-内部结算参考", description = "内部结算审批通过参考完成量聚合查询（强制基地隔离）")
@RestController
@RequestMapping("/api/base-portal/internal-settle")
@RequiredArgsConstructor
public class BasePortalInternalSettleController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BasePortalInternalSettleService settleService;

    @GetMapping("/approved-yield-ref")
    @Operation(summary = "查询当月经产量审批通过的基地完成量参考",
            description = "按 (zone=2, base_id) 隔离并按项目×计价明细聚合；仅供核对参考，严禁以个人超量替代基地核准量")
    public ApiResult<BasePortalInternalSettleRefResult> approvedYieldRef(
            @RequestParam Long baseId,
            @RequestParam(required = false) Long projectId,
            @RequestParam String ym) {
        List<Object> rows = List.copyOf(settleService.listApprovedYieldRefs(baseId, projectId, ym));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_INTERNAL_SETTLE_REF, rows,
                roles.current(), BasePortalInternalSettleRefResult::new));
    }
}
