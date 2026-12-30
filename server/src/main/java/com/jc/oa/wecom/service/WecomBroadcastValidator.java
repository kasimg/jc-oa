package com.jc.oa.wecom.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.wecom.WecomConstants;
import com.jc.oa.wecom.WecomErrorCode;
import com.jc.oa.wecom.dto.WecomBroadcastRequest;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/**
 * 群发写校验 (红线 I-24 外置组件): 注解表达不了的规则在这层 —— 内容 UTF-8 字节长上限、
 * 群 id 元素非空; service 一行委托。
 *
 * <p>必填/条数上限等格式类校验仍在 DTO 注解 (@NotBlank/@NotEmpty/@Size), 本组件的必填兜底
 * 是入口防御 (非 controller 入口调用也拒空值白耗一次企微调用)。</p>
 */
@Component
public class WecomBroadcastValidator {

    /** 建群发入参规则: 超长拒不自拆 (字节长按 UTF-8 算, 中文一字三字节) */
    public void assertSendable(WecomBroadcastRequest req) {
        if (!OaTexts.hasText(req.sender()) || !OaTexts.hasText(req.content())) {
            throw WecomErrorCode.FORM_INVALID.of();
        }
        WecomErrorCode.FORM_INVALID.requireNonEmpty(req.chatIdList());
        for (String chatId : req.chatIdList()) {
            if (!OaTexts.hasText(chatId)) {
                throw WecomErrorCode.FORM_INVALID.of();
            }
        }
        if (req.content().getBytes(StandardCharsets.UTF_8).length > WecomConstants.CONTENT_MAX_BYTES) {
            throw WecomErrorCode.CONTENT_TOO_LONG.of();
        }
    }
}