package com.jc.oa.wecom.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.wecom.WecomConstants;
import com.jc.oa.wecom.dto.WecomBroadcastRequest;
import com.jc.oa.wecom.dto.WecomBroadcastResult;
import com.jc.oa.wecom.dto.WecomGroupListResult;
import com.jc.oa.wecom.dto.WecomGroupMsgResult;
import com.jc.oa.wecom.dto.WecomGroupMsgResultRequest;
import com.jc.oa.wecom.service.WecomBroadcastService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 企微客户群群发写端点 (建任务 + 回查执行结果 + 群列表 + 刷新群列表, 同点管 act:wecom.broadcast)。
 *
 * <p>回查与群列表也走 POST: 读闸豁免清单冻结只减不增, GET 透传无 readKey 可登记, 且上游企微接口
 * 本身均 POST —— 四端点同挂 {@code @RequiresPoint}, 一行委托 service, 业务判断不进 controller。</p>
 *
 * <p>能力边界: 只建群发任务, 消息真进群须群主在企微客户端手动点发送 (msgid ≠ 已进群)。</p>
 */
@Tag(name = "企微客户群群发", description = "建群发任务 + 回查执行结果 + 客户群列表 + 刷新群列表 (纯透传不落库)")
@RestController
@RequestMapping("/api/wecom")
@RequiredArgsConstructor
public class WecomBroadcastController {

    private final WecomBroadcastService broadcastService;

    @RequiresPoint(WecomConstants.BROADCAST_POINT)
    @PostMapping("/broadcast")
    @Operation(summary = "建客户群群发任务",
            description = "chatIdList + sender(群主 userid) + content(纯文本 ≤4000 UTF-8 字节); "
                    + "回 msgid 与 failList, 群主须在企微客户端手动点发送才进群")
    public ApiResult<WecomBroadcastResult> broadcast(@Valid @RequestBody WecomBroadcastRequest req) {
        return ApiResult.ok(broadcastService.broadcast(req));
    }

    @RequiresPoint(WecomConstants.BROADCAST_POINT)
    @PostMapping("/broadcast/result")
    @Operation(summary = "回查群发执行结果",
            description = "msgid = 建任务时拿到的任务 id; 回 detailList(userid/status 0未发1已发/failReason)")
    public ApiResult<WecomGroupMsgResult> result(@Valid @RequestBody WecomGroupMsgResultRequest req) {
        return ApiResult.ok(broadcastService.result(req));
    }

    @RequiresPoint(WecomConstants.BROADCAST_POINT)
    @PostMapping("/groups")
    @Operation(summary = "获取客户群列表",
            description = "拉企微可见客户群, 返回 groups(chatId/name/owner/status); "
                    + "owner = 群主 userid 可直接作群发 sender, 清单读定时刷新内存快照")
    public ApiResult<WecomGroupListResult> groups() {
        return ApiResult.ok(broadcastService.groups());
    }

    @RequiresPoint(WecomConstants.BROADCAST_POINT)
    @PostMapping("/groups/refresh")
    @Operation(summary = "刷新客户群列表（强制获取最新）",
            description = "同步全量拉取企微客户群并替换内存快照, 返回与 /groups 同形状的最新列表; "
                    + "上游失败折 WECOM-0002 且保留旧快照")
    public ApiResult<WecomGroupListResult> refreshGroups() {
        return ApiResult.ok(broadcastService.refreshGroups());
    }
}