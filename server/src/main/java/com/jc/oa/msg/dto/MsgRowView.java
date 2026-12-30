package com.jc.oa.msg.dto;

import java.util.List;

/**
 * 消息行出参 (契约 message.md §1 逐键 {id,type,title,body,link,to,at,createdAt,read}):
 * read 由接收侧 status.read_at 现算, to = 收件人 username 单元素数组 (§5-B3)。
 */
public record MsgRowView(long id, String type, String title, String body, String link,
        List<String> to, String at, String createdAt, boolean read) {
}
