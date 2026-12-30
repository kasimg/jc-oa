package com.jc.oa.msg.factory;

import com.jc.oa.msg.entity.SysMessageEntity;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaTexts;

/**
 * 消息域实体初始化出口): 站内消息行「造行」单点。
 * 收件人装载留 MsgWriteService; content 空白归 NULL 与「不预建 status 行」的口径注释见调用侧。
 * 已读状态行 2026-11-14 起由 mapper ON CONFLICT 单源 upsert 写入, 不再经本类造行。
 */
@Component
public class MsgFactory {

    /** 站内消息一行 (category 0 普通; sender_id 会话外=NULL 系统触发, createdBy 同源) */
    public SysMessageEntity message(String msgType, String title, String body, String jumpUrl,
            Long receiverId, Long senderId) {
        SysMessageEntity row = new SysMessageEntity();
        row.setMsgType(msgType);
        row.setCategory(0);
        row.setTitle(title);
        row.setContent(OaTexts.blankToNull(body));
        row.setJumpUrl(jumpUrl);
        row.setReceiverId(receiverId);
        row.setSenderId(senderId);
        row.setCreatedBy(senderId);
        return row;
    }
}
