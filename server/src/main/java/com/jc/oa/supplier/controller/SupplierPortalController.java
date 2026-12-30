package com.jc.oa.supplier.controller;

import com.jc.oa.common.web.ApiResult;
import com.jc.oa.supplier.dto.PortalActivateRequest;
import com.jc.oa.supplier.dto.PortalActivateView;
import com.jc.oa.supplier.dto.PortalDraftView;
import com.jc.oa.supplier.dto.PortalInviteInfoView;
import com.jc.oa.supplier.dto.PortalLoginView;
import com.jc.oa.supplier.dto.PortalLoginRequest;
import com.jc.oa.supplier.service.SupplierPortalService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 供应商门户端点 (契约 §2, 范围裁定随 D-sup 落地): /api/portal/login 在 S2 permit
 * 名单内 (冻结); invite-info 与 activate 是邀约落地页/激活的**匿名语义端点** ——
 * 供应商打开链接时无会话, 已在 SecurityConfig 以最小化方式放行 (契约新增, 报告已列)。
 * activate 匿名可调但成功即建立会话 (激活即登录, D-portal 联调补)。
 * GET /draft 是登录后的门户自助读口 (B6b 2026-11-07, 不进 permit 名单): 档案按会话 sid 定,
 * 不收前端 id; 与本类其余端点同属门户自助面, 不吃读键收窄链 (ReadEndpointArchTest 门户豁免同条)。
 */
@Tag(name = "供应商门户", description = "邀约落地/自设密码激活/门户登录")
@RestController
@RequestMapping("/api/portal")
@RequiredArgsConstructor
public class SupplierPortalController {

    private final SupplierPortalService portalService;

    @GetMapping("/invite-info")
    @Operation(summary = "邀约链接信息", description = "token 三态探测 valid|used|expired, 匿名可调")
    public ApiResult<PortalInviteInfoView> inviteInfo(
            @RequestParam("token") String token) {
        return ApiResult.ok(portalService.inviteInfo(token));
    }

    @PostMapping("/activate")
    @Operation(summary = "激活入驻", description = "自设密码开 s00xx 账号, 不建单 (开闸由首填 change-submit 承载); 激活即建立会话")
    public ApiResult<PortalActivateView> activate(@Valid @RequestBody PortalActivateRequest req,
            HttpServletRequest request, HttpServletResponse response) {
        return ApiResult.ok(portalService.activate(req, request, response));
    }

    @PostMapping("/login")
    @Operation(summary = "门户登录", description = "s00xx+密码 → 会话 Cookie (S2 permit 名单冻结项)")
    public ApiResult<PortalLoginView> login(@Valid @RequestBody PortalLoginRequest req,
            HttpServletRequest request, HttpServletResponse response) {
        return ApiResult.ok(portalService.login(req, request, response));
    }

    @GetMapping("/draft")
    @Operation(summary = "读本档草稿", description = "供应商会话按会话 sid 读自己的 draft_payload (不收前端 id, "
            + "形状同 /supplier/draft-save 请求体); 非供应商会话或无草稿 draft=null")
    public ApiResult<PortalDraftView> draft() {
        return ApiResult.ok(portalService.draft());
    }
}
