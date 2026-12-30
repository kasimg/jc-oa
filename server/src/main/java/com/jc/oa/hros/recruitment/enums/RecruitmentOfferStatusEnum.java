package com.jc.oa.hros.recruitment.enums;

/**
 * Offer 状态 (hros_rec_offer.status)。〔自研定案, recruitment.md §3.4 回填〕
 * 原站 offer 族只抓到 batch_valid_submit 与 offer_status 词面「待回复1/已接受2/已失效3/已拒绝4」〔包〕,
 * 单发/详情/重发/撤回端点〔待探测〕; 本仓收口五档并显式动作化:
 * 1 待发 →(send)→ 2 已发待接受 →(accept/decline)→ 3 已接受 / 4 已拒绝;
 * 1 或 2 →(withdraw)→ 5 已撤回 (承接原站「失效」语义, 撤回后可再签新 offer = 重发等价形态);
 * 3/4/5 为终局定格态 (不可编辑 REC-1075、不可再动作 REC-1076)。
 * 「有效」= 待发或未回收 (1/2): 一人同时至多一张 (partial unique + REC-1072);
 * 已接受 (3) 是候选人 50→53 已入职跃迁的前置闸证据 (REC-1077, 照面试闸 REC-1066 手法)。
 */
public enum RecruitmentOfferStatusEnum {

    PENDING(1, "待发", false),
    SENT(2, "已发待接受", false),
    ACCEPTED(3, "已接受", true),
    DECLINED(4, "已拒绝", true),
    WITHDRAWN(5, "已撤回", true);

    private final int code;
    private final String text;
    private final boolean settled;

    RecruitmentOfferStatusEnum(int code, String text, boolean settled) {
        this.code = code;
        this.text = text;
        this.settled = settled;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 终局定格态 (已接受/已拒绝/已撤回): 不可编辑、不可再动作 */
    public boolean settled() {
        return settled;
    }

    /** 有效态 (待发/已发待接受): 占「一人一张有效 offer」唯一位 (partial unique 同口径) */
    public boolean active() {
        return !settled;
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null) */
    public static RecruitmentOfferStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (RecruitmentOfferStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        RecruitmentOfferStatusEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
