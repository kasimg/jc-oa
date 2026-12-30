package com.jc.oa.wecom.dto;

import com.jc.oa.wecom.WecomConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/wecom/broadcast 请求体 (建企业群发任务): 群 id 列表 + 发送人 (须为这些群的群主,
 * 归属由调用方保证, API 不预校验 —— 无效群由企微 fail_list 现形) + 纯文本内容。
 *
 * <p>内容字节长 (UTF-8 ≤4000) 注解表达不了, 在 {@code WecomBroadcastValidator} 判;
 * chat_type / allow_select 不收 (服务端固定 group / false)。</p>
 */
public record WecomBroadcastRequest(

        @NotEmpty(message = "客户群 ID 列表为必填")
        @Size(max = WecomConstants.CHAT_ID_MAX, message = "单次群发客户群数超上限")
        List<String> chatIdList,

        @NotBlank(message = "发送人（群主）userid 为必填") String sender,

        @NotBlank(message = "群发内容为必填") String content) {
}