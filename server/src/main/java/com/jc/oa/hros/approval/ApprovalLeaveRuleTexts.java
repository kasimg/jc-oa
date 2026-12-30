package com.jc.oa.hros.approval;

/**
 * 假种规则词表 (配给刀③; 自 ApprovalConstants 分文件防 300 行, 同域多文件 红线 21):
 * 请假单 ext 资格字段键 / hros_leave_type.ext 规则参数键 / 资格校验文案模板。
 */
public final class ApprovalLeaveRuleTexts {

    // ==== 请假单 ext 资格字段键 (按假种条件显隐, web 申请弹窗写入) ====
    /** 婚假: 结婚登记日期 (yyyy-MM-dd) */
    public static final String EXT_KEY_MARRIAGE_DATE = "marriageDate";
    /** 婚假: 再婚自报勾选 (档案婚姻现状是婚后快照, 历史状态不可靠 → 自报+审批把关) */
    public static final String EXT_KEY_RE_MARRIED = "reMarried";
    /** 产假: 子类型 1正常/2难产/3流产未满4月/4满4月/5满7月 */
    public static final String EXT_KEY_MATERNITY_KIND = "maternityKind";
    /** 产假: 多胞胎数 (活产婴儿数, 缺省 0) */
    public static final String EXT_KEY_BABIES = "babies";
    /** 丧假: 亲属关系 1父母/2配偶/3子女/4配偶父母 */
    public static final String EXT_KEY_RELATIVE_TYPE = "relativeType";
    /** 丧假: 亲属去世日期 (yyyy-MM-dd) */
    public static final String EXT_KEY_DEATH_DATE = "deathDate";

    // ==== hros_leave_type.ext 规则参数键 (V208 种子形状, ApprovalLeaveRuleUtils 消费) ====
    public static final String RULE_KEY_ATTACH_LABEL = "attachLabel";
    public static final String RULE_KEY_ATTACH_MIN_DAYS = "attachMinDays";
    public static final String RULE_KEY_NATURAL_DAYS = "naturalDays";
    public static final String RULE_KEY_MONTHLY_CAP = "monthlyCapDays";
    public static final String RULE_KEY_MAX_DAYS = "maxDays";

    // ==== 文案模板 ====
    /** 事假 ≥1 天且有年假余额时的追加提示 (政策: 事假不计薪, 提示优先年假; 非阻断) */
    public static final String HINT_USE_ANNUAL_FIRST = "事假不计薪；您当前有年假余额 %s 天，建议优先休年假";
    /** 附件必填文案 ({} = 规则配置的附件名) */
    public static final String TEXT_ATTACHMENT_REQUIRED = "该假种须上传附件「%s」";
    /** 多条提示连接符 */
    public static final String HINT_SEPARATOR = "；";

    private ApprovalLeaveRuleTexts() {
    }
}
