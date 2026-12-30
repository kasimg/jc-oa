package com.jc.oa.wecom.dto;

import java.util.List;

/**
 * 建群发任务回包壳 (add_msg_template 透传): msgid = 群发任务 id, failList = 企微判无效的群 id 原样。
 *
 * <p><b>msgid ≠ 消息已进群</b>: 群主须在企微客户端手动点发送, 之后经
 * POST /api/wecom/broadcast/result 回查 status=1 才是已发。</p>
 */
public record WecomBroadcastResult(String msgid, List<String> failList) {
}