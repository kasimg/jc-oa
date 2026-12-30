package com.jc.oa.hros.recruitment.enums;

/**
 * 面试形式 (hros_rec_interview.way)。码值取原站 bundle interview_way 枚举原值
 * 1 现场 / 2 电话 / 3 视频 (recruitment.md §2.4 〔包：interview_ways 枚举〕),
 * 顺序即码值序, 文案单源本枚举 (视图 wayText 禁散写)。
 */
public enum RecruitmentInterviewWayEnum {

    ONSITE(1, "现场面试"),
    PHONE(2, "电话面试"),
    VIDEO(3, "视频面试");

    private final int code;
    private final String text;

    RecruitmentInterviewWayEnum(int code, String text) {
        this.code = code;
        this.text = text;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null) */
    public static RecruitmentInterviewWayEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (RecruitmentInterviewWayEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        RecruitmentInterviewWayEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
