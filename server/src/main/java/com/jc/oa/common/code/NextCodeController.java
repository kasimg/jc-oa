package com.jc.oa.common.code;

import com.jc.oa.common.web.ApiResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务端发号端点 (OPT-B2) —— {@code GET /api/next-code?domain=&period=}。
 * 注册表装配、参数规整与未知域语义都在 {@link NextCodeService} (③ controller 只转发)；
 * 未登录由 SecurityConfig 的 {@code anyRequest.authenticated} 拦成 401，本清单不动
 * (D 线冻结 permitAll)。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class NextCodeController {

    private final NextCodeService service;

    @GetMapping("/next-code")
    public ApiResult<NextCodeView> nextCode(@RequestParam String domain,
            @RequestParam(required = false, defaultValue = "") String period) {
        return ApiResult.ok(service.nextCode(domain, period));
    }
}
