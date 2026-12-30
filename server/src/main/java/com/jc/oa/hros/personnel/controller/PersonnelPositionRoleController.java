package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.PositionRoleSaveRequest;
import com.jc.oa.hros.org.dto.PositionView;
import com.jc.oa.hros.personnel.service.PersonnelPositionRoleWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 岗位对应角色写端点 (刀2 联动 2026-11-01; 2026-11-07 域边界从严刀随写服务自 org 迁入
 * personnel: 消费 system 门面的胶水归消费域, 端点 URL {@code /api/org/position/role}
 * 与权限点 {@code act:org.position.role} 逐字保留, 原站前端零改动 —— 点值常量继续从
 * org 常量类引, personnel→org 合法)。
 */
@Tag(name = "组织架构-岗位", description = "岗位对应角色维护")
@RestController
@RequestMapping("/api/org/position")
@RequiredArgsConstructor
public class PersonnelPositionRoleController {

    private final PersonnelPositionRoleWriteService writeService;

    @RequiresPoint(OrgConstants.POSITION_ROLE_POINT)
    @PostMapping("/role")
    @Operation(summary = "保存岗位对应角色", description = "刀2 岗位→角色联动维护面 (写闸独立于岗位编辑, "
            + "仅管理员+总经办): roleId 空 = 清映射; 预置/停用角色拒 (SYS-0119/0120); "
            + "变更落 sys_oper_log 授权面 + 岗位变更记录")
    public ApiResult<PositionView> saveRole(@Valid @RequestBody PositionRoleSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }
}
