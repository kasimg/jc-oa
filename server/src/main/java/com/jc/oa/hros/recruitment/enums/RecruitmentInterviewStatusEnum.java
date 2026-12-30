package com.jc.oa.hros.recruitment.enums;

/**
 * 面试状态 (hros_rec_interview.status)。〔自研定案〕原站面试族的取数/流转端点未取证
 * (recruitment.md §3.5「新建面试〔待探测〕」, 只抓到 cancel/sign/comment 路径),
 * 本仓收口四档: 1 待面 → 2 完成 / 3 爽约 (经 finish 登记), 1 待面 → 4 取消 (经 cancel);
 * 2/3/4 为定格态 (不可再改 REC-1065)。已完成面试是候选人 40→50/43 跃迁的前置闸证据 (REC-1066)。
 */
public enum RecruitmentInterviewStatusEnum {

    PENDING(1, "待面", false),
    DONE(2, "完成", true),
    NO_SHOW(3, "爽约", true),
    CANCELLED(4, "取消", true);

    private final int code;
    private final String text;
    private final boolean settled;

    RecruitmentInterviewStatusEnum(int code, String text, boolean settled) {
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

    /** 定格态 (完成/爽约/取消): 不可再编辑、登记或取消 */
    public boolean settled() {
        return settled;
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null) */
    public static RecruitmentInterviewStatusEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (RecruitmentInterviewStatusEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        RecruitmentInterviewStatusEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
