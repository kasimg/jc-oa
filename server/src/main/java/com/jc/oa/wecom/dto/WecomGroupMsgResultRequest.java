package com.jc.oa.wecom.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/wecom/broadcast/result 请求体: msgid = 建群发任务时拿到的任务 id。
 */
public record WecomGroupMsgResultRequest(

        @NotBlank(message = "msgid 为必填") String msgid) {
}