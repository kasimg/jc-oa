package com.jc.oa.msg.dto;

/** 消息模板写请求 (msgType 定位; 保存只改标题/正文, 变量契约固定)。 */
public final class MsgTemplateRequest {

    private MsgTemplateRequest() {
    }

    public record Save(String msgType, String title, String content) {
    }

    public record Restore(String msgType) {
    }
}
