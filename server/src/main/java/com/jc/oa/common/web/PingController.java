package com.jc.oa.common.web;

import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import com.jc.oa.common.config.OaProps;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * 存活探针 — compose healthcheck / deploy.sh / 冒烟共用 (工程细化 §11.6)。
 * 顺带承担 envelope 契约的运行时冒烟: code=OK + traceId 必在。
 */
@Tag(name = "框架", description = "存活与契约探针")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PingController {

    /** 探针响应 (金额/主键字符串化约定不影响本接口 — 均为短字符串字段) */
    public record PingData(String app, String status, LocalDateTime time) {
    }

    private final OaProps oaProps;

    @GetMapping("/ping")
    @Operation(summary = "存活探针", description = "返回 envelope: code=OK, data.app=应用名")
    public ApiResult<PingData> ping() {
        return ApiResult.ok(new PingData(oaProps.appName(), WebConstants.UP_TEXT, OaTime.now()));
    }
}
