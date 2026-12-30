package com.jc.oa.hros.recruitment;

/**
 * 招聘域常量 (读键 / 写权限点 / 值域闸值), 收编散落字面量 (红线 C21)。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 */
public final class RecruitmentConstants {

    // ==== 读键 (GET /api/recruitment/* 响应壳 @PolicyKey 引用) ====
    public static final String KEY_CHANNELS = "recruitmentChannels";
    public static final String KEY_CANDIDATES = "recruitmentCandidates";
    public static final String KEY_CANDIDATE_OPTIONS = "recruitmentCandidateOptions";
    public static final String KEY_CANDIDATE = "recruitmentCandidate";
    public static final String KEY_FUNNEL = "recruitmentFunnel";
    public static final String KEY_JOBS = "recruitmentJobs";
    public static final String KEY_JOB_OPTIONS = "recruitmentJobOptions";
    public static final String KEY_JOB = "recruitmentJob";
    public static final String KEY_INTERVIEWS = "recruitmentInterviews";
    public static final String KEY_CANDIDATE_INTERVIEWS = "recruitmentCandidateInterviews";
    public static final String KEY_OFFERS = "recruitmentOffers";
    public static final String KEY_OFFER = "recruitmentOffer";
    public static final String KEY_CANDIDATE_OFFERS = "recruitmentCandidateOffers";
    public static final String KEY_TALENTPOOLS = "recruitmentTalentpools";
    public static final String KEY_TALENTPOOL = "recruitmentTalentpool";

    /** mapper @Param 名 (数据域闸可见岗位集 in 查询引用) */
    public static final String PARAM_POSITION_IDS = "positionIds";

    // ==== 写权限点 (@RequiresPoint 引用; 一期仅 admin 基线持有, PointGate admin 恒通) ====
    public static final String CHANNEL_EDIT_POINT = "recruitment.channel.edit";
    public static final String CANDIDATE_EDIT_POINT = "recruitment.candidate.edit";
    public static final String JOB_EDIT_POINT = "recruitment.job.edit";
    public static final String INTERVIEW_EDIT_POINT = "recruitment.interview.edit";
    public static final String OFFER_EDIT_POINT = "recruitment.offer.edit";
    public static final String TALENTPOOL_EDIT_POINT = "recruitment.talentpool.edit";

    /** 手机号闸词面 (写侧 REC-1011; 一期仅形态校验, 不做真实短信触达验证) */
    public static final String MOBILE_REGEX = "1\\d{10}";

    /** 渠道排序值域 (DB CHECK 双钉; 越界 REC-1003) */
    public static final int CHANNEL_SORT_MIN = 0;
    public static final int CHANNEL_SORT_MAX = 9999;

    /** 招聘人数值域 (DB CHECK 双钉; 越界 REC-1053) */
    public static final int HEADCOUNT_MIN = 1;
    public static final int HEADCOUNT_MAX = 999;

    /** 面试分页视角 (GET /api/recruitment/interviews?scope=; 〔自研定案〕原站日程视图〔待探测〕) */
    public static final String INTERVIEW_SCOPE_TODAY = "today";
    public static final String INTERVIEW_SCOPE_UPCOMING = "upcoming";
    public static final String INTERVIEW_SCOPE_ALL = "all";

    /** 建档留痕行固定备注 (from NULL → 待初筛; 流转备注缺省时的展示动因) */
    public static final String STAGE_LOG_CREATE_REMARK = "建档登记";

    // ==== Offer 链 (深化第二刀; 状态机词面/值域闸值, 动作词面供 REC-1076 出码) ====

    /** Offer 动作词面 (状态机闸报错用, 禁业务代码散写拼接) */
    public static final String OFFER_ACTION_SEND = "发送";
    public static final String OFFER_ACTION_ACCEPT = "接受";
    public static final String OFFER_ACTION_DECLINE = "拒绝";
    public static final String OFFER_ACTION_WITHDRAW = "撤回";

    /** 薪资金额上限词面 (BigDecimal 字符串构造, 红线 5; 越界 REC-1074; DB CHECK >= 0 双钉) */
    public static final String OFFER_SALARY_MAX_TEXT = "999999.99";

    /** 薪资金额最大小数位 (DB NUMERIC(10,2) 同口径) */
    public static final int OFFER_SALARY_MAX_SCALE = 2;

    // ==== 人才库 (深化第二刀) ====

    /** 标签单项最大字数 (trim 后越界 REC-1083) */
    public static final int TALENTPOOL_TAG_MAX_LEN = 20;

    /** 人才库标签 JSONB 包含筛 SQL 尾巴 (wrapper apply 参数化位 {0}; 方法词表刀收编域常量, 同 SQL_LIMIT_ONE 口径) */
    public static final String TALENTPOOL_TAGS_CONTAINS_SQL = "tags @> {0}::jsonb";


    private RecruitmentConstants() {
    }
}
