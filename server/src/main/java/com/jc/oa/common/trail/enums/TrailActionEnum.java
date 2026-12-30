package com.jc.oa.common.trail.enums;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 留痕触发动作词表 (码 + 中文展示词): 调用方传码或中文均可, 读侧统一出中文 actionText。
 */
public enum TrailActionEnum {

    CREATE("新建"),
    UPDATE("修改"),
    CORRECT("更正"),
    DELETE("删除"),
    SOURCE_UPLOAD("上传凭证"),
    OCR_SAVE("OCR登记"),
    SUBMIT("提交"),
    PASS("通过"),
    REJECT("驳回"),
    WITHDRAW("撤回"),
    CONFIRM("确认"),
    LINK("关联结算"),
    UNLINK("解除关联"),
    LOSE("标记未成交"),
    LINK_PROJECT("关联项目"),
    RECHECK("重新核对"),
    EXPLAIN("补充说明"),
    PAY_REGISTER("付款登记"),
    PAY_REVERSE("付款红冲"),
    VOID("作废"),
    STATUS("状态流转"),
    OTHER("操作");

    private final String text;

    TrailActionEnum(String text) {
        this.text = text;
    }

    public String code() {
        return name();
    }

    public String text() {
        return text;
    }

    public static String textOf(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        for (TrailActionEnum item : values()) {
            if (item.name().equalsIgnoreCase(value) || item.text.equals(value)) {
                return item.text;
            }
        }
        return value;
    }

    /** 动作码归一: 已知中文回码, 未知值原样 (展示走 textOf 兜底) */
    public static String codeOf(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        for (TrailActionEnum item : values()) {
            if (item.name().equalsIgnoreCase(value) || item.text.equals(value)) {
                return item.code();
            }
        }
        return value;
    }

    /** 展示词表快照 (文档/测试用) */
    public static Map<String, String> texts() {
        Map<String, String> out = new LinkedHashMap<>();
        for (TrailActionEnum item : values()) {
            out.put(item.code(), item.text());
        }
        return out;
    }
}
