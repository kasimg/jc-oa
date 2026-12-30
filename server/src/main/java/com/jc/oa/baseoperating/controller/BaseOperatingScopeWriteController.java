package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseUserScopeSaveRequest;
import com.jc.oa.baseoperating.mapping.BaseOperatingMapping.BaseUserScopeView;
import com.jc.oa.baseoperating.service.BaseUserScopeWriteService;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地经营范围授权写端点（总部兼管指定基地 / 全部基地授权）。
 */
@Tag(name = "基地经营-写", description = "账号基地访问范围授权")
@RestController
@RequestMapping("/api/base-operating")
@RequiredArgsConstructor
public class BaseOperatingScopeWriteController {

    private final BaseUserScopeWriteService writeService;

    @PostMapping("/user-scope")
    @RequiresPoint(BaseOperatingConstants.POINT_SYSADMIN_DATASCOPE)
    @Operation(summary = "保存账号基地访问范围", description = "DEFAULT=仅所属基地 / SPECIFIED=指定基地 / ALL=全部启用基地")
    public ApiResult<BaseUserScopeView> saveUserScope(@Valid @RequestBody BaseUserScopeSaveRequest req) {
        return ApiResult.ok(writeService.save(req.userId(), req.scopeMode(), req.baseIds()));
    }
}
