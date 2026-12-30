package com.jc.oa.msg.controller;

import com.jc.oa.common.web.ApiResult;
import com.jc.oa.msg.MsgConstants;
import com.jc.oa.msg.service.MsgWriteService;
import com.jc.oa.msg.dto.MsgPublishView;
import com.jc.oa.msg.dto.MsgReadView;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 消息域写端点 (契约 message.md §2) —— 三动作: POST /api/msg/publish (发布公告,
 * 全员广播 {inserted})、POST /api/msg/read (单条已读 {updated},) 与
 * POST /api/msg/read-all (全部已读, {updated} 幂等)。
 * HTTP 恒 200, 业务失败走 envelope code (MSG-0001/0002); 无角色闸口 (照 reim 惯例,
 * 权限留给 S 线); 操作人一律会话主体 (sender_id = 发布人 id)。
 */
@Tag(name = "消息中心", description = "站内消息公告发布与已读置态 (V6 双表, receiver 每人一行)")
@RestController
@RequestMapping("/api/msg")
@RequiredArgsConstructor
public class MsgController {

    private final MsgWriteService writeService;

    /** record 组件名与请求体键一致 (title/body; body 可空) */
    public record PublishRequest(String title, String body) {
    }

    /** record 组件名与请求体键一致 (id; 前端两轨 number|string 都收 —— Jackson 字符串数字强转 Long) */
    public record ReadRequest(Long id) {
    }

    @RequiresPoint(MsgConstants.NOTICE_POINT)
    @PostMapping("/publish")
    public ApiResult<MsgPublishView> publish(@RequestBody PublishRequest req) {
        return ApiResult.ok(writeService.publish(req.title(), req.body()));
    }

    /** 单条已读 : 只动自己的行, 个人自助动作无闸口 (与 read-all 同族, 生成器 NO_GATE 登记) */
    @PostMapping("/read")
    public ApiResult<MsgReadView> read(@RequestBody ReadRequest req) {
        return ApiResult.ok(writeService.readOne(req.id()));
    }

    @PostMapping("/read-all")
    public ApiResult<MsgReadView> readAll() {
        return ApiResult.ok(writeService.readAll());
    }
}
