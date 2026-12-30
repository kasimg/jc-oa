package com.jc.oa.msg.controller;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.SecuritySessionService;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.msg.dto.PushBindRequest;
import com.jc.oa.msg.dto.PushDeviceView;
import com.jc.oa.msg.service.PushDeviceWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 移动端推送绑定 (app 登录后调): bind 幂等 upsert (同人同 CID), status 查自己的绑定。
 * 自助会话类端点, 无权限点 (写闸 ALLOWLIST 豁免, 同 Auth); 未登录被 security 链拦在门外。
 */
@Tag(name = "推送绑定", description = "移动端 CID 绑定/查询 (自助)")
@RestController
@RequestMapping("/api/push")
@RequiredArgsConstructor
public class PushController {

    private final PushDeviceWriteService pushDevices;
    private final SecuritySessionService sessions;

    @PostMapping("/bind")
    @Operation(summary = "绑定当前登录人的推送 CID", description = "同人同 CID 幂等; 重绑刷新平台串")
    public ApiResult<Void> bind(@Valid @RequestBody PushBindRequest req) {
        pushDevices.bind(sessions.current().userId(), OaTexts.trim(req.cid()), req.platform());
        return ApiResult.ok(null);
    }

    @PostMapping("/unbind")
    @Operation(summary = "解绑当前登录人的推送 CID", description = "登出时调; 未绑定静默成功")
    public ApiResult<Void> unbind(@Valid @RequestBody PushBindRequest req) {
        pushDevices.unbind(sessions.current().userId(), OaTexts.trim(req.cid()));
        return ApiResult.ok(null);
    }

    @GetMapping("/status")
    @Operation(summary = "我的推送绑定列表", description = "当前登录人的全部设备 (boundAt=首绑时间)")
    public ApiResult<List<PushDeviceView>> status() {
        List<PushDeviceView> rows = pushDevices.listOf(sessions.current().userId())
                .stream().map(r -> new PushDeviceView(r.getCid(), r.getPlatform(), r.getCreatedAt()))
                .toList();
        return ApiResult.ok(rows);
    }
}
