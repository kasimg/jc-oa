package com.jc.oa.ai.controller;

import com.jc.oa.ai.dto.AiKeyCreateRequest;
import com.jc.oa.ai.dto.AiKeyCreatedView;
import com.jc.oa.ai.dto.AiKeyListView;
import com.jc.oa.ai.dto.AiKeyRevokeRequest;
import com.jc.oa.ai.service.AiKeyQueryService;
import com.jc.oa.ai.service.AiKeyWriteService;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.security.SecuritySessionService;
import com.jc.oa.common.web.ApiResult;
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
 * 个人接入密钥管理 (刀1, 计划档 §3.3): 走会话链与 OA 信封; 全员自助, 一律以会话主体 userId 为界
 * (只动自己的行), 照 KbFileWriteController#delete 先例走 NO_GATE + ALLOWLIST 双登记。
 */
@Tag(name = "AI 接入", description = "员工个人 API 密钥管理")
@RestController
@RequestMapping("/api/aiKeys")
@RequiredArgsConstructor
public class AiKeyController {

    private final AiKeyQueryService queryService;
    private final AiKeyWriteService writeService;
    private final SecuritySessionService securitySessionService;

    @GetMapping
    @Operation(summary = "本人密钥列表", description = "只含会话主体自己的密钥, createdAt 倒序; 不含明文与摘要")
    public ApiResult<AiKeyListView> list() {
        LoginPrincipal principal = securitySessionService.current();
        return ApiResult.ok(queryService.listMine(principal.userId()));
    }

    @PostMapping("/create")
    @Operation(summary = "创建个人接入密钥", description = "有效期 30/90/180/365 天; 明文仅在本次响应出现一次")
    public ApiResult<AiKeyCreatedView> create(@Valid @RequestBody AiKeyCreateRequest req) {
        LoginPrincipal principal = securitySessionService.current();
        return ApiResult.ok(writeService.create(principal.userId(),
                OaTexts.trim(req.name()), req.ttlDays()));
    }

    @PostMapping("/revoke")
    @Operation(summary = "撤销本人密钥", description = "查无或非本人 → AI-0006; 已撤销再撤幂等成功")
    public ApiResult<Void> revoke(@Valid @RequestBody AiKeyRevokeRequest req) {
        LoginPrincipal principal = securitySessionService.current();
        writeService.revoke(principal.userId(), req.id());
        return ApiResult.ok(null);
    }
}
