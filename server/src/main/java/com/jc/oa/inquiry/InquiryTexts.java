package com.jc.oa.inquiry;

/**
 * 询报价记录域中文文案单点: 状态文案 (与 constants/state-texts.json inquiry.status 族逐字一致).
 */
public final class InquiryTexts {

    /** 状态: 0 跟进中 */
    public static final String STATE_OPEN = "跟进中";
    /** 状态: 1 已成交 (关联项目) */
    public static final String STATE_WON = "已成交";
    /** 状态: 2 未成交 */
    public static final String STATE_LOST = "未成交";

    /** 状态文案数组: 下标 = 状态码 */
    public static final String[] STATE_TEXT = {STATE_OPEN, STATE_WON, STATE_LOST};

    /** 状态流转动作文案 (留痕) */
    public static final String ACT_LOST = "标记未成交";
    public static final String ACT_LINK_PROJECT = "关联项目";

    private InquiryTexts() {
    }
}
