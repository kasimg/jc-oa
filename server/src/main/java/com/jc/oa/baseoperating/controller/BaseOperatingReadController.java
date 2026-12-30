package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingBasesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingRosterResult;
import com.jc.oa.baseoperating.dto.BaseOperatingUserScopeResult;
import com.jc.oa.baseoperating.service.BaseOperatingQueryService;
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
 * 基地经营读端点（全部经 ReadGate 过闸，服务端严格校验基地访问范围与粗粒度功能权限）。
 */
@Tag(name = "基地经营-读", description = "可见基地切换 / 实时花名册 / 账号基地访问范围")
@RestController
@RequestMapping("/api/base-operating")
@RequiredArgsConstructor
public class BaseOperatingReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseOperatingQueryService queryService;

    @GetMapping("/bases")
    @Operation(summary = "可见已启用基地列表", description = "按账号基地访问范围返回已启用基地经营核算的基地列表")
    public ApiResult<BaseOperatingBasesResult> bases() {
        List<Object> rows = List.copyOf(queryService.bases());
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_BASES, rows, roles.current(),
                BaseOperatingBasesResult::new));
    }

    @GetMapping("/roster")
    @Operation(summary = "实时基地人员花名册", description = "返回选定基地绑定组织及下级在职人员，不含逐人工资")
    public ApiResult<BaseOperatingRosterResult> roster(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String kw) {
        List<Object> rows = List.copyOf(queryService.roster(baseId, kw));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ROSTER, rows, roles.current(),
                BaseOperatingRosterResult::new));
    }

    @GetMapping("/user-scope")
    @Operation(summary = "账号基地访问范围配置", description = "读取指定账号当前基地访问范围授权（sysadmin.datascope）")
    public ApiResult<BaseOperatingUserScopeResult> userScope(@RequestParam long userId) {
        List<Object> rows = List.of(queryService.userScope(userId));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_USER_SCOPE, rows, roles.current(),
                BaseOperatingUserScopeResult::new));
    }
}
