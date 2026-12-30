package com.jc.oa.wecom.service;

import com.jc.oa.wecom.dto.WecomBroadcastRequest;
import com.jc.oa.wecom.dto.WecomBroadcastResult;
import com.jc.oa.wecom.dto.WecomGroupListResult;
import com.jc.oa.wecom.dto.WecomGroupMsgResult;
import com.jc.oa.wecom.dto.WecomGroupMsgResultRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 企微客户群群发编排: 委托校验 → 调通道 → 透传回包, 三段无规则块 (规则外置
 * {@link WecomBroadcastValidator}, 通道细节在 {@link WecomProvider})。
 *
 * <p>纯透传不落库 (无业务表、无 mapper、无写库点故无事务注解); 审计由既有 OpLogAspect
 * 自动覆盖写端点, 零新审计代码。</p>
 */
@Service
@RequiredArgsConstructor
public class WecomBroadcastService {

    private final WecomBroadcastValidator validator;
    private final WecomProvider provider;

    /** 建群发任务: 拿到 msgid ≠ 消息进群, 群主须在企微客户端手动点发送 */
    public WecomBroadcastResult broadcast(WecomBroadcastRequest req) {
        validator.assertSendable(req);
        return provider.broadcast(req);
    }

    /** 回查执行结果 (逐群主 status 0 未发 / 1 已发) */
    public WecomGroupMsgResult result(WecomGroupMsgResultRequest req) {
        return provider.result(req.msgid());
    }

    /** 客户群列表 (chatId/name/owner/status; owner 可直接作群发 sender) */
    public WecomGroupListResult groups() {
        return provider.groups();
    }

    /** 强制刷新客户群列表并返回最新快照 (失败折 WECOM-0002 且保留旧快照) */
    public WecomGroupListResult refreshGroups() {
        return provider.refreshGroups();
    }
}