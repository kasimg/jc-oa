package com.jc.oa.msg.service;

import com.jc.oa.msg.notify.NotifyChannelWriter;
import com.jc.oa.msg.notify.NotifyConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * site 渠道: 站内信。落 sys_message (每人一行), 与既有公告/定向投递同一写服务,
 * 已读/未读仍由 sys_message_status 承载。
 */
@Component
@RequiredArgsConstructor
public class SiteMessageChannelWriter implements NotifyChannelWriter {

    private final MsgWriteService msgWriteService;

    @Override
    public String channel() {
        return NotifyConstants.CHANNEL_SITE;
    }

    @Override
    public int write(Message message) {
        return msgWriteService.notifyReceivers(message.receiverIds(), message.templateKey(),
                message.title(), message.body(), message.jumpUrl());
    }
}
