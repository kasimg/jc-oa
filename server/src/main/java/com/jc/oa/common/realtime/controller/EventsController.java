package com.jc.oa.common.realtime.controller;

import com.jc.oa.common.realtime.EventRegistry;
import com.jc.oa.common.realtime.RealtimeConstants;
import com.jc.oa.common.security.ActorUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 实时事件流 (SSE 长连, 实时事件刀 2026-11-15): 一条 {@code GET /api/events} 通道,
 * 事件两类 —— 定向 {@code {"type":"message"}} 与广播 {@code {"type":"data-changed","domain":...}};
 * 帧不带业务内容, 前端收到后自行重拉 (静默换水)。
 *
 * <p>鉴权: 会话 (security 链 {@code anyRequest.authenticated}), 未登录 401 不进本方法;
 * 非行集读键故不经 {@link com.jc.oa.common.permission.ReadGate}, 已登记
 * {@code ReadEndpointArchTest.READ_ENDPOINT_EXEMPT} (同 {@code FileController} 非 ApiResult 直返先例)。</p>
 *
 * <p>连接表 = 进程内单实例口径 ({@link EventRegistry}), 无超时 ({@code STREAM_TIMEOUT_MS=0});
 * {@code X-Accel-Buffering: no} 让 nginx 不缓冲流式响应, 心跳注释帧防网关空闲断流。</p>
 */
@Tag(name = "实时事件", description = "SSE 事件流 (会话鉴权; 单实例进程内连接表)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class EventsController {

    private final EventRegistry registry;

    /** 建立事件流连接: 立即回一行注释帧 {@code : connected}, 之后按扫描线程推送 */
    @GetMapping(path = RealtimeConstants.PATH_EVENTS, produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "实时事件流 (SSE)", description = "首帧注释 : connected; 事件 {type:message} 定向 / {type:data-changed,domain} 广播")
    public SseEmitter events(HttpServletResponse response) {
        response.setHeader(RealtimeConstants.HEADER_NO_BUFFERING, RealtimeConstants.HEADER_NO_BUFFERING_VALUE);
        return registry.open(ActorUtils.require().userId());
    }
}
