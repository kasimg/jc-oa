package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.OrgScopeInfoReadResult;
import com.jc.oa.hros.org.dto.OrgScopeUpdateRequest;
import com.jc.oa.hros.org.dto.OrgSwitchReadResult;
import com.jc.oa.hros.org.service.OrgSwitchScopeQueryService;
import com.jc.oa.hros.org.service.OrgSwitchScopeWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 组织形态层 4a 段 2 端点: 租户开关 (只读, 原站 GET-only) + 数据范围读写。
 * 读端点经 ReadGate 过闸 (data 为扁平对象, 不套 {rows, hiddenColumns} 壳);
 * 写端点复用组织编辑点 org.department.edit (原站功能粒度 = 组织域 edit 一档, §7.8)。
 */
@Tag(name = "组织架构-开关与数据范围", description = "租户开关 7 键只读 / 数据范围四类勾选树")
@RestController
@RequestMapping("/api/org")
@RequiredArgsConstructor
public class OrgSettingController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final OrgSwitchScopeQueryService queryService;
    private final OrgSwitchScopeWriteService writeService;

    @GetMapping("/switchs")
    @Operation(summary = "租户组织开关", description = "7 个 snake_case 布尔键扁平对象; 缺行按 false 兜底; "
            + "原站写口不可观测 (POST/PUT 405), 本段不提供写端点")
    public ApiResult<OrgSwitchReadResult> switchs() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_ORG_SWITCH,
                queryService.switchs(), roles.current(), OrgSwitchReadResult::of));
    }

    @GetMapping("/scope/info")
    @Operation(summary = "数据范围勾选树", description = "四键 work_area/dept/contract_company/"
            + "business_line; dept 取未删且启用树, work_area 取未删树, 空类回 {}; "
            + "后两类沙箱无实体源恒回 {}")
    public ApiResult<OrgScopeInfoReadResult> scopeInfo() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_ORG_SCOPE,
                queryService.scopeInfo(), roles.current(), OrgScopeInfoReadResult::of));
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/scope/update")
    @Operation(summary = "保存数据范围", description = "原站写口不可观测, 沙箱自定: 整类覆盖 "
            + "{scopeType, selectAll, objectIds}; selectAll=true 清空明细; "
            + "非法类型 ORG-1089 / 对象不存在 ORG-1090")
    public ApiResult<Void> updateScope(@Valid @RequestBody OrgScopeUpdateRequest req) {
        writeService.updateScope(req);
        return ApiResult.ok(null);
    }
}
