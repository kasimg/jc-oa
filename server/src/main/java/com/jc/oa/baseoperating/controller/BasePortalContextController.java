package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BasePortalContextResult;
import com.jc.oa.baseoperating.service.BasePortalContextService;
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
 * 基地门户上下文读端点（经 ReadGate 过闸，服务端强制 (zone=2, base_id) fail-closed 隔离）。
 */
@Tag(name = "基地门户-上下文", description = "基地门户可访问基地列表、基地锁死状态与角色能力位")
@RestController
@RequestMapping("/api/base-portal")
@RequiredArgsConstructor
public class BasePortalContextController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BasePortalContextService contextService;

    @GetMapping("/context")
    @Operation(summary = "获取基地门户上下文", description = "按当前员工基地访问范围返回可访问已启用基地、切换能力与门户角色")
    public ApiResult<BasePortalContextResult> context(@RequestParam(required = false) Long baseId) {
        List<Object> rows = List.of(contextService.context(baseId));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_CONTEXT, rows,
                roles.current(), BasePortalContextResult::new));
    }
}
