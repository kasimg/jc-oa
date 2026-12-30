package com.jc.oa.msg.dto;

import java.util.List;

/** 消息模板管理读形状 (前端消息模板页签直吃; 未注册模板 editable=false)。 */
public final class MsgTemplateView {

    private MsgTemplateView() {
    }

    /** 变量契约 (后端声明; label/sample 供编辑与预览) */
    public record Var(String name, String label, String type, String sample) {
    }

    /** 编辑留痕: 新→旧 */
    public record Log(String action, String who, String at, String from, String to) {
    }

    public record Row(String msgType, String name, String title, String content,
            String defaultTitle, String defaultContent, List<Var> vars, boolean editable,
            String updatedAt, List<Log> logs) {
    }

    public record ListResult(List<Row> rows) {
    }
}
