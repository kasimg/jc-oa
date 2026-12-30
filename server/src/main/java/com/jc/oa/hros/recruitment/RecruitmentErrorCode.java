package com.jc.oa.hros.recruitment;

import com.jc.oa.common.web.ErrorCode;

/**
 * 招聘域错误码 (REC-1xxx) —— 业务失败一律 HTTP 200 + envelope code (照 ATT/PER-1xxx 先例)。
 * 与原站差异显式化 (原站招聘统计类 API 未进已抓 chunk, 写侧形态由 bundle 路径台账推断,
 * 详见 recruitment.md 回填):
 * ① 漏斗档位取原站枚举 30~54 原值裁剪为八档 (41 已面试/42 面试通过并入 40/50,
 *    51 已发Offer/52 待入职不进漏斗 —— 深化第二刀 Offer 链落为 50 档平行实体, 差异⑥);
 * ② 终局档位 (32/43/53/54) 不可再流转 (REC-1022), 非法跃迁显式拒 (REC-1021)
 *    —— 原站逐条许可矩阵只抓到片段〔待探测〕, 本仓按自研单链状态机收口;
 * ③ 同渠道同手机防撞档 (REC-1012, 软删行不占位), 原站清理口径 clean_up_records 不做;
 * ④ 「已入职」不联动 personnel 建员工 (重联动后置), 留档即终局态本身, 不预留桥接列;
 * ⑤ 深化第一刀 (V114) 补职位与面试两段: 职位扩展档一岗位一条 (REC-1052) + 停招拦新挂
 *    (REC-1055) + 删岗守卫 (REC-1054); 面试只做「排面状态轻闸 REC-1064 + 录用前置闸
 *    REC-1066」, 原站 query_validate_info 日历冲突/额度校验〔待探测〕一律不做;
 * ⑥ 深化第二刀 (V116) 补 Offer 链与人才库: Offer 五档自研状态机 (REC-1070~1077) +
 *    一人一张有效 offer (REC-1072) + 入职前置闸 (REC-1077, 照 REC-1066 手法, 50→54 不设闸);
 *    人才库只收终局档 32/43/54 (REC-1081), 「转候选人重新跟进」不做 (漏斗不可逆, 登记后置)。
 */
public enum RecruitmentErrorCode implements ErrorCode {

    /** 渠道不存在 (含逻辑删 / id 非数字) */
    CHANNEL_NOT_FOUND("REC-1001", "招聘渠道不存在或已删除"),

    /** 渠道名未删行内唯一 (编辑排除自身) */
    CHANNEL_NAME_DUPLICATE("REC-1002", "渠道名称「{}」已存在"),

    /** 渠道排序值域 0~9999 */
    CHANNEL_SORT_INVALID("REC-1003", "渠道排序值 {} 须为 0~9999"),

    /** 停用渠道不可新挂候选人 (编辑换渠道同闸; 已挂档不强制清退) */
    CHANNEL_DISABLED("REC-1004", "招聘渠道已停用，不可新挂候选人"),

    /** 候选人不存在 (含逻辑删) */
    CANDIDATE_NOT_FOUND("REC-1010", "候选人不存在或已删除"),

    /** 手机号形态闸: 1 开头 11 位数字 */
    MOBILE_INVALID("REC-1011", "手机号 {} 不是合法的 11 位手机号"),

    /** 同渠道同手机重复建档 (软删行不占位; DB partial unique 兜底) */
    CANDIDATE_DUPLICATE("REC-1012", "同渠道下手机号 {} 已有候选人投递记录，请勿重复建档"),

    /** 写侧入口 id 必须为数字串 (渠道/候选人 id; 读侧筛选才允许非法值折未筛选) */
    ID_INVALID("REC-1013", "id {} 不是合法数字"),

    /** 漏斗档位码非八档之一 */
    STAGE_CODE_INVALID("REC-1020", "漏斗状态 {} 不是合法档位"),

    /** 非法跃迁 (非终局态之间不在单链许可集内, 含同档自跃) */
    TRANSITION_INVALID("REC-1021", "不允许从「{}」流转到「{}」"),

    /** 终局态 (初筛淘汰/未录/已入职/放弃) 不可再流转 (差异②) */
    STAGE_TERMINAL("REC-1022", "候选人已处于终局状态「{}」，不可再流转"),

    /** 有未删候选人挂档的渠道不可删 (一期无「停用即隔离」口径, 显式守卫) */
    CHANNEL_HAS_CANDIDATES("REC-1030", "该渠道仍有候选人挂档，不可删除"),

    /** 投递日期格式闸 (yyyy-MM-dd) */
    DATE_INVALID("REC-1040", "投递日期 {} 不是合法的 yyyy-MM-dd"),

    // ==== 招聘职位 (深化第一刀; 职位主数据复用 org hros_position, 本域只建扩展档) ====

    /** 招聘职位不存在 (含逻辑删 / id 非数字) */
    JOB_NOT_FOUND("REC-1050", "招聘职位不存在或已删除"),

    /** 关联岗位在 org 域不存在或已删除 (跨域只读反查 RecruitmentPositionRefMapper) */
    JOB_POSITION_UNAVAILABLE("REC-1051", "关联岗位 {} 不存在或已删除"),

    /** 一岗位一条在招记录 (未删行内唯一, 编辑排除自身; DB partial unique 兜底) */
    JOB_POSITION_DUPLICATE("REC-1052", "岗位「{}」已有招聘职位记录，请勿重复建岗"),

    /** 招聘人数值域 1~999 (DB CHECK 双钉) */
    JOB_HEADCOUNT_INVALID("REC-1053", "招聘人数 {} 须为 1~999"),

    /** 仍有候选人挂该职位 (未删) 不可删 (先清候选人或解除挂靠) */
    JOB_HAS_CANDIDATES("REC-1054", "该职位仍有候选人投递记录，不可删除"),

    /** 停止招聘的职位不可新挂/换挂候选人 (既有挂档不强制清退, 同停用渠道 REC-1004 口径) */
    JOB_CLOSED("REC-1055", "该职位已停止招聘，不可新挂候选人"),

    /** 投放渠道 id 非数字 / 渠道不存在 (hros_rec_channel 未删行) */
    JOB_CHANNEL_INVALID("REC-1056", "投放渠道 {} 不是合法的未删除渠道 id"),

    /** 候选人挂的岗位在招聘侧没有扩展档 (职位必须先建招聘记录才可挂) */
    CANDIDATE_JOB_NOT_OPEN("REC-1057", "岗位「{}」还没有招聘职位记录，候选人不可挂靠"),

    // ==== 面试安排 (深化第一刀; 轻闸: 排面状态闸 + 录用前置闸, 无日历冲突检测) ====

    /** 面试记录不存在 (含逻辑删) */
    INTERVIEW_NOT_FOUND("REC-1060", "面试记录不存在或已删除"),

    /** 面试时刻格式闸 (yyyy-MM-dd HH:mm) */
    INTERVIEW_TIME_INVALID("REC-1061", "面试时间 {} 不是合法的 yyyy-MM-dd HH:mm"),

    /** 面试形式非 1 现场 / 2 电话 / 3 视频 */
    INTERVIEW_WAY_INVALID("REC-1062", "面试形式 {} 不是合法码值（1 现场/2 电话/3 视频）"),

    /** 面试结果登记码非 2 完成 / 3 爽约 */
    INTERVIEW_RESULT_INVALID("REC-1063", "面试结果 {} 不是合法码值（2 完成/3 爽约）"),

    /** 候选人档位不可排面 (只许 31 初筛通过 或 40 面试中; 40 档允许追加多轮) */
    INTERVIEW_STAGE_NOT_ALLOWED("REC-1064", "候选人当前处于「{}」，不可安排面试（须初筛通过或面试中）"),

    /** 非待面态不可再改/登记/取消 (完成·爽约·取消皆定格) */
    INTERVIEW_NOT_PENDING("REC-1065", "该面试已是「{}」状态，不可再变更"),

    /** 40 面试中 跃 50 录用 / 43 未录 的前置闸: 须至少一场已完成面试〔自研定案轻闸〕 */
    INTERVIEW_DONE_REQUIRED("REC-1066", "候选人还没有已完成的面试，不可进入录用或淘汰结论"),

    // ==== Offer 链 (深化第二刀; V116 hros_rec_offer, 八档漏斗单链零改动的平行实体) ====

    /** Offer 记录不存在 (含逻辑删 / id 非数字) */
    OFFER_NOT_FOUND("REC-1070", "Offer 记录不存在或已删除"),

    /** 新建 Offer 只许 50 录用档候选人 (其余档位显式拒〔自研定案〕) */
    OFFER_STAGE_NOT_ALLOWED("REC-1071", "候选人当前处于「{}」，不可签发 Offer（须录用档）"),

    /** 一人同时至多一张有效 offer (待发/已发待接受; 终局行与软删行不占位; DB partial unique 兜底) */
    OFFER_ACTIVE_DUPLICATE("REC-1072", "该候选人已有有效 Offer（待发或未回收），请勿重复签发"),

    /** Offer 日期形态闸 (预计入职日 / 有效期截止日, yyyy-MM-dd) */
    OFFER_DATE_INVALID("REC-1073", "日期 {} 不是合法的 yyyy-MM-dd"),

    /** Offer 薪资金额闸 (非数字 / 负值 / 越界 0~999999.99 / 超 2 位小数) */
    OFFER_SALARY_INVALID("REC-1074", "Offer 薪资金额 {} 不合法（须 0~999999.99 且最多两位小数）"),

    /** 编辑闸: 只有待发草稿可改内容 (已发文案已触达候选人须撤回重签, 终局定格不可改〔自研定案〕) */
    OFFER_NOT_EDITABLE("REC-1075", "Offer 已是「{}」状态，不可编辑"),

    /** 动作状态机闸: send 只从待发, accept/decline 只从已发待接受, withdraw 不许从终局 (带原状态+动作出码) */
    OFFER_ACTION_INVALID("REC-1076", "Offer 当前为「{}」，不可执行「{}」"),

    /** 候选人 50 录用 → 53 已入职 前置闸: 须存在已接受 Offer〔自研定案轻闸, 照 REC-1066 手法; 50→54 不设闸〕 */
    OFFER_ACCEPTED_REQUIRED("REC-1077", "候选人还没有已接受的 Offer，不可流转为已入职"),

    // ==== 人才库 (深化第二刀; V116 hros_rec_talentpool, 终局档候选人沉淀位) ====

    /** 人才库记录不存在 (含逻辑删 / id 非数字) */
    TALENTPOOL_NOT_FOUND("REC-1080", "人才库记录不存在或已删除"),

    /** 入池只许终局档 32 初筛淘汰 / 43 未录 / 54 放弃 (53 已入职转员工口径不归池〔自研定案〕) */
    TALENTPOOL_STAGE_NOT_ALLOWED("REC-1081", "候选人当前处于「{}」，仅终局档（初筛淘汰/未录/放弃）可入人才库"),

    /** 一人一池位 (未删行内唯一, 出池 = 软删后可再入; DB partial unique 兜底) */
    TALENTPOOL_DUPLICATE("REC-1082", "该候选人已在人才库中，请勿重复入池"),

    /** 标签形态闸 (trim 后空或超 20 字) */
    TALENTPOOL_TAG_INVALID("REC-1083", "标签 {} 不合法（为空或超过 20 字）");

    private final String code;
    private final String message;

    RecruitmentErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
