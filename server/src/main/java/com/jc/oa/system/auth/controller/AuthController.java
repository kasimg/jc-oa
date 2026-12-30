package com.jc.oa.system.auth.controller;

import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.security.SecuritySessionService;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.system.auth.dto.ChangePasswordRequest;
import com.jc.oa.system.auth.dto.LoginRequest;
import com.jc.oa.system.auth.dto.MeView;
import com.jc.oa.system.auth.service.AuthService;
import com.jc.oa.system.entity.SysUserEntity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口 (BR-SYS-2, scaffold-auth-login)。
 * 会话: Spring Session JDBC (8h), Cookie HttpOnly+SameSite=Lax; 登出即时失效。
 */
@Tag(name = "认证", description = "登录/登出/当前用户/改密")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final SecuritySessionService securitySessionService;

    @PostMapping("/login")
    @Operation(summary = "登录", description = "账号+密码 (BR-SYS-2); 返回 mustChangePassword 供前端跳转")
    public ApiResult<MeView> login(@Valid @RequestBody LoginRequest req,
            HttpServletRequest request, HttpServletResponse response) {
        SysUserEntity user = authService.login(req.username(), req.password(), request);
        securitySessionService.establish(request, response, toPrincipal(user));
        return ApiResult.ok(authService.me(user.getId()));
    }

    @PostMapping("/logout")
    @Operation(summary = "登出", description = "失效当前会话")
    public ApiResult<Void> logout(HttpServletRequest request) {
        securitySessionService.clear(request);
        return ApiResult.ok(null);
    }

    @GetMapping("/me")
    @Operation(summary = "当前用户", description = "按 session 主体重读库, 停用/改密状态即时生效")
    public ApiResult<MeView> me() {
        LoginPrincipal principal = securitySessionService.current();
        return ApiResult.ok(authService.me(principal.userId()));
    }

    @PostMapping("/password")
    @Operation(summary = "本人改密", description = "校验原密码与规则 (§11.5); 成功后刷新会话主体, 解除首登限制")
    public ApiResult<Void> changePassword(@Valid @RequestBody ChangePasswordRequest req,
            HttpServletRequest request, HttpServletResponse response) {
        LoginPrincipal principal = securitySessionService.current();
        authService.changePassword(principal.userId(), req.oldPassword(), req.newPassword());
        MeView fresh = authService.me(principal.userId());
        securitySessionService.establish(request, response,
                new LoginPrincipal(fresh.id(), fresh.username(), fresh.nickname(),
                        fresh.mustChangePassword()));
        return ApiResult.ok(null);
    }

    private LoginPrincipal toPrincipal(SysUserEntity user) {
        return new LoginPrincipal(user.getId(), user.getUsername(), user.getNickname(),
                Boolean.TRUE.equals(user.getMustChangePassword()));
    }
}
