package com.jc.oa.hros.recruitment.enums;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 招聘漏斗档位 (hros_rec_candidate.status) —— 状态机单源。
 * 〔自研定案, 差异登记 recruitment.md 回填〕码值取原站 bundle 枚举 30~54 的原值裁剪:
 * 原站 12 档只留 8 档 —— 41 已面试/42 面试通过并入 40「面试中」(面试安排实体本刀不做),
 * 51 已发Offer/52 待入职随 Offer 链后置; 原站 43 面试淘汰语义改词面「未录」、
 * 50 拟录用改「录用」、54 放弃录用改「放弃」, 归类 (recruiting/employed/eliminated)
 * 与原站分组口径 {30,31,40,41,42,50,51,52}/{53}/{32,43,54} 折算一致。
 * 单链跃迁许可 (终局不可逆, 逐条矩阵原站〔待探测〕, 本仓自研收口):
 * 30→{31,32}; 31→{40,32}; 40→{50,43}; 50→{53,54}; 终局 {32,43,53,54} 无出边。
 */
public enum RecruitmentStageEnum {

    SCREEN_PENDING(30, "待初筛", false),
    SCREEN_PASSED(31, "初筛通过", false),
    SCREEN_REJECTED(32, "初筛淘汰", true),
    INTERVIEWING(40, "面试中", false),
    INTERVIEW_REJECTED(43, "未录", true),
    HIRED_DECISION(50, "录用", false),
    ONBOARDED(53, "已入职", true),
    GIVEN_UP(54, "放弃", true);

    /** 单链许可跃迁集 (静态表, 枚举本体构造期不前向引用) */
    private static final Map<RecruitmentStageEnum, Set<RecruitmentStageEnum>> TRANSITIONS =
            new EnumMap<>(RecruitmentStageEnum.class);

    static {
        TRANSITIONS.put(SCREEN_PENDING, EnumSet.of(SCREEN_PASSED, SCREEN_REJECTED));
        TRANSITIONS.put(SCREEN_PASSED, EnumSet.of(INTERVIEWING, SCREEN_REJECTED));
        TRANSITIONS.put(INTERVIEWING, EnumSet.of(HIRED_DECISION, INTERVIEW_REJECTED));
        TRANSITIONS.put(HIRED_DECISION, EnumSet.of(ONBOARDED, GIVEN_UP));
    }

    private final int code;
    private final String text;
    private final boolean terminal;

    RecruitmentStageEnum(int code, String text, boolean terminal) {
        this.code = code;
        this.text = text;
        this.terminal = terminal;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 终局档 (不可逆): 初筛淘汰 / 未录 / 已入职 / 放弃 */
    public boolean terminal() {
        return terminal;
    }

    /** 本档 → 目标档是否许可 (终局档无出边恒 false; 同档自跃恒 false) */
    public boolean canMoveTo(RecruitmentStageEnum target) {
        return target != null && TRANSITIONS.getOrDefault(this, Set.of()).contains(target);
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null) */
    public static RecruitmentStageEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (RecruitmentStageEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        RecruitmentStageEnum found = ofCode(code);
        return found == null ? "" : found.text;
    }
}
