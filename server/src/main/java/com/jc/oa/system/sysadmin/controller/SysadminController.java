package com.jc.oa.system.sysadmin.controller;

import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.EntryResponse;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.FieldAclView;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.SysadminMeView;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.RoleRow;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.RolesResponse;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.UserDataScope;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.UserRow;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.UsersResponse;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.FieldAclSave;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.RoleDelete;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.RolePoints;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.UserDataScopeSave;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.RoleToggle;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.RoleUpsert;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.UserCreate;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.UserResetPassword;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.UserToggle;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.UserUpdate;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.service.SysadminFieldAclService;
import com.jc.oa.system.sysadmin.service.SysadminMeQuery;
import com.jc.oa.system.sysadmin.service.SysadminRoleQuery;
import com.jc.oa.system.sysadmin.service.SysadminRoleService;
import com.jc.oa.system.sysadmin.service.SysadminUserQuery;
import com.jc.oa.system.sysadmin.service.SysadminUserDataScopeQuery;
import com.jc.oa.system.sysadmin.service.SysadminUserDataScopeWriteService;
import com.jc.oa.system.sysadmin.service.SysadminUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统管理接口 (契约 §1-B ~ §2)。
 *
 * <p>读 = 5 个域内 GET (账号表 / 角色表 / 权限上下文 / 入口诊断 / 角色字段 ACL 配置, FA4);
 * 写 = 10 个动作式 POST, HTTP 恒 200、业务失败走 envelope code,
 * {@code data} 一律回变更后**完整读行**供前端原地回灌。</p>
 *
 * <p>权限点沿用 V4 若依种子语义 (§5-B8): 前端不做角色闸口, 后端按 {@code @perm.has(...)} 拦;
 * V4 已把全部 sys_menu 授予 admin 角色, 故 seed 库与非 seed 库 admin 都放行, 非管理员 → AUTH-403。
 * {@code /me} 与 {@code /entry} 不设权限点 —— 任何已登录用户都要拿自己的权限上下文。</p>
 */
@Tag(name = "系统管理", description = "账号/角色/权限点")
@RestController
@RequestMapping("/api/sysadmin")
@RequiredArgsConstructor
public class SysadminController {

    private final SysadminUserQuery userQuery;
    private final SysadminRoleQuery roleQuery;
    private final SysadminMeQuery meQuery;
    private final SysadminUserService userService;
    private final SysadminRoleService roleService;
    private final SysadminFieldAclService fieldAclService;
    private final SysadminUserDataScopeQuery userDataScopeQuery;
    private final SysadminUserDataScopeWriteService userDataScopeWriteService;

    @GetMapping("/users")
    @Operation(summary = "账号列表", description = "users + roles 下拉同源; 行序 id DESC")
    @PreAuthorize("@perm.has('system:user:list')")
    public ApiResult<UsersResponse> users() {
        return ApiResult.ok(userQuery.usersResponse());
    }

    @GetMapping("/roles")
    @Operation(summary = "角色列表", description = "功能点目录 tree + roles 行 + bases 基线目录")
    @PreAuthorize("@perm.has('system:role:list')")
    public ApiResult<RolesResponse> roles() {
        return ApiResult.ok(roleQuery.rolesResponse());
    }

    @GetMapping("/me")
    @Operation(summary = "权限上下文", description = "原站 /api/system/me: user/role/menuMatrix/roleNames/writable/custVisible")
    public ApiResult<SysadminMeView> me() {
        return ApiResult.ok(meQuery.me(ActorUtils.idOrNull()));
    }

    @GetMapping("/entry")
    @Operation(summary = "入口诊断", description = "原站 /api/system/entry; portal 恒 false")
    public ApiResult<EntryResponse> entry() {
        return ApiResult.ok(meQuery.entry());
    }

    @PostMapping("/user-create")
    @Operation(summary = "建号", description = "初始口令 ≥6 位, 首登强制改密 (mustChangePwd=false 可免)")
    @RequiresPoint(SysadminConstants.USER_CREATE_POINT)
    public ApiResult<UserRow> userCreate(@Valid @RequestBody UserCreate req) {
        return ApiResult.ok(userService.create(req));
    }

    @PostMapping("/user-update")
    @Operation(summary = "改号", description = "逐字段 diff 留痕; 角色换绑走追加式绑定")
    @RequiresPoint(SysadminConstants.USER_UPDATE_POINT)
    public ApiResult<UserRow> userUpdate(@Valid @RequestBody UserUpdate req) {
        return ApiResult.ok(userService.update(req));
    }

    @PostMapping("/user-toggle")
    @Operation(summary = "账号启停", description = "显式传 enabled 幂等")
    @RequiresPoint(SysadminConstants.USER_TOGGLE_POINT)
    public ApiResult<UserRow> userToggle(@Valid @RequestBody UserToggle req) {
        return ApiResult.ok(userService.toggle(req));
    }

    @PostMapping("/user-reset-password")
    @Operation(summary = "重置口令", description = "解锁定 + 清失败计数, 恒强制首登改密; 留痕 ****** → ******")
    @RequiresPoint(SysadminConstants.USER_RESET_PWD_POINT)
    public ApiResult<UserRow> userReset(@Valid @RequestBody UserResetPassword req) {
        return ApiResult.ok(userService.resetPassword(req));
    }

    @PostMapping("/role-create")
    @Operation(summary = "建角色", description = "自定义角色, 可选单级父角色")
    @RequiresPoint(SysadminConstants.ROLE_CREATE_POINT)
    public ApiResult<RoleRow> roleCreate(@Valid @RequestBody RoleUpsert req) {
        return ApiResult.ok(roleService.create(req));
    }

    @PostMapping("/role-update")
    @Operation(summary = "改角色", description = "预置角色仅名称/描述可改")
    @RequiresPoint(SystemConstants.ROLE_UPDATE_POINT)
    public ApiResult<RoleRow> roleUpdate(@Valid @RequestBody RoleUpsert req) {
        return ApiResult.ok(roleService.update(req));
    }

    @PostMapping("/role-toggle")
    @Operation(summary = "角色启停", description = "停用后从下拉与继承目录消失")
    @RequiresPoint(SystemConstants.ROLE_UPDATE_POINT)
    public ApiResult<RoleRow> roleToggle(@Valid @RequestBody RoleToggle req) {
        return ApiResult.ok(roleService.toggle(req));
    }

    @PostMapping("/role-delete")
    @Operation(summary = "删角色", description = "逻辑删; 预置与已挂账号者拒")
    @RequiresPoint(SystemConstants.ROLE_UPDATE_POINT)
    public ApiResult<Void> roleDelete(@Valid @RequestBody RoleDelete req) {
        roleService.delete(req);
        return ApiResult.ok(null);
    }

    @PostMapping("/role-points")
    @Operation(summary = "存权限点", description = "树序自选点集, 保存即生效; ±diff 留痕 sys_oper_log 授权面")
    @RequiresPoint({SysadminConstants.ROLE_ASSIGN_POINT, SysadminConstants.ROLE_ASSIGN_CAN_POINT})
    public ApiResult<RoleRow> rolePoints(@Valid @RequestBody RolePoints req) {
        return ApiResult.ok(roleService.points(req));
    }

    @GetMapping("/role-field-acl")
    // 划界: 读端点接口闸照红线 A-3 用 @PreAuthorize; 与写端点同 URI 会一并通过写闸 (拦截器按 URI
    // 判定, 方法无关) —— 字段配置读本就是 admin 面 (V4 seed 仅 admin 持 system:* 点), 不另拆读路径
    @Operation(summary = "角色字段 ACL 配置", description = "覆盖行原文 + 全登记字段生效态与来源层 (FA4, FA5 界面直吃)")
    @PreAuthorize("@perm.has('system:role:list')")
    public ApiResult<FieldAclView> roleFieldAcl(@RequestParam String code) {
        return ApiResult.ok(fieldAclService.view(code));
    }

    @PostMapping("/role-field-acl")
    @Operation(summary = "存角色字段覆盖行", description = "整行保存即生效; 空表=删覆盖行回落基线默认; 未登记/非法态拒写")
    @RequiresPoint(SysadminConstants.ROLE_FIELD_ACL_POINT)
    public ApiResult<FieldAclView> roleFieldAclSave(@Valid @RequestBody FieldAclSave req) {
        return ApiResult.ok(fieldAclService.save(req));
    }

    @GetMapping("/user-data-scope")
    // 读端点接口闸照红线 A-3; 写闸走树点 act:sysadmin.datascope (can 形 sysadmin.datascope)
    @Operation(summary = "账号数据域配置", description = "档位 + 手动清单节点 (governance §12, 方案 D)")
    @PreAuthorize("@perm.has('system:user:list')")
    public ApiResult<UserDataScope> userDataScope(@RequestParam long userId) {
        return ApiResult.ok(userDataScopeQuery.view(userId));
    }

    @PostMapping("/user-data-scope")
    @Operation(summary = "存账号数据域", description = "档位 1..6; 档位=2 时 nodeIds 必填, 其余档清空清单")
    @RequiresPoint(SysadminConstants.USER_DATA_SCOPE_POINT)
    public ApiResult<UserDataScope> userDataScopeSave(
            @Valid @RequestBody UserDataScopeSave req) {
        return ApiResult.ok(userDataScopeWriteService.save(req.userId(), req.scope(), req.nodeIds()));
    }
}
