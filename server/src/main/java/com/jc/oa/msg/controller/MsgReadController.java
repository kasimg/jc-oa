package com.jc.oa.msg.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.msg.dto.MsgReadResult;
import com.jc.oa.msg.service.MsgQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 消息域读端点 (B8b, bootstrap 退役): GET /api/messages —— 键名 = readKey = 现 policy 键,
 * 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns}; 数据源 = {@link MsgQueryService}
 * (B9b 聚合退役后为唯一读轨)
 * scope=serverFiltered: 收件人过滤在服务端装配内完成 (receiver = 当前会话人 + 接收侧未软删),
 * 闸不再裁行; 行 9 键契约形状 {id,type,title,body,link,to,at,createdAt,read}, title/body 均
 * 服务端下发原文, 无跨域显示键零 Q-C 落点。
 */
@Tag(name = "消息中心", description = "当前登录人消息行集 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class MsgReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final MsgQueryService queryService;

    @GetMapping("/messages")
    @Operation(summary = "当前登录人消息行集",
            description = "ReadGate 过闸 (scope=serverFiltered, receiver 过滤在服务端装配内); "
                    + "行 9 键直发 (created_at DESC + id DESC; read 由接收侧 status.read_at 现算, "
                    + "at 服务端现算中文相对时间)")
    public ApiResult<MsgReadResult> messages() {
        return ApiResult.ok(gate.page(BootstrapKeys.MESSAGES,
                queryService.msgViews(), roles.current(), MsgReadResult::new));
    }
}
