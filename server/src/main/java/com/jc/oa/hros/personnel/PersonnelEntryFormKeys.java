package com.jc.oa.hros.personnel;

/**
 * 入职登记表载荷键与链接格式单源 (Keys 定义文件)。
 * 键名 = 门户提交体与员工主档回写映射共用的字段键; 改键必须同步门户数据层与字段配置。
 */
public final class PersonnelEntryFormKeys {

    // ==== 基本信息 ====
    public static final String EMP_NAME = "empName";
    public static final String SEX = "sex";
    public static final String BIRTHDAY = "birthday";
    public static final String CREDENTIALS_TYPE = "credentialsType";
    public static final String CREDENTIALS_NO = "credentialsNo";
    public static final String NATION = "nation";
    public static final String POLITICS_STATUS = "politicsStatus";
    public static final String IS_MARRIED = "isMarried";
    public static final String HAS_CHILDREN = "hasChildren";
    public static final String FIRST_WORK_DATE = "firstWorkDate";
    public static final String NATIVE_CITY_NAME = "nativeCityName";
    public static final String ACCOUNT_TYPE = "accountType";
    public static final String ACCOUNT_CITY_NAME = "accountCityName";
    public static final String ACCOUNT_ADDRESS = "accountAddress";
    public static final String EDUCATION = "education";
    public static final String SCHOOL = "school";
    public static final String PROFESSION = "profession";
    public static final String ENROLLMENT_DT = "enrollmentDt";
    public static final String GRADUATION_DT = "graduationDt";
    public static final String WORK_NAME = "workName";
    public static final String WORK_DUTY = "workDuty";

    // ==== 联系方式 ====
    public static final String MOBILE = "mobile";
    public static final String EMAIL = "email";
    public static final String QQ = "qq";
    public static final String WECHAT = "wechat";
    public static final String RESIDENTIAL_ADDRESS = "residentialAddress";

    // ==== 银行 / 社保公积金 ====
    public static final String BANK_NAME = "bankName";
    public static final String BANK = "bank";
    public static final String WAGE_CARD_NO = "wageCardNo";
    public static final String IS_FIRST_SOCIAL_SECURITY = "isFirstSocialsecurity";
    public static final String SOCIAL_SECURITY_PC_NO = "socialSecurityPcNo";
    public static final String IS_FIRST_HOUSING_FUND = "isFirstHousingfund";
    public static final String HOUSING_FUND_NO = "housingFundNo";

    // ==== 经历 / 证书 / 培训 (多行段内键) ====
    public static final String WORK_START_DT = "workStartDt";
    public static final String WORK_END_DT = "workEndDt";
    public static final String WORK_LEAVE_REASON = "workLeaveReason";
    public static final String REFEREE = "referee";
    public static final String REFEREE_TEL = "refereeTel";
    public static final String WORK_REMARK = "workRemark";
    public static final String SKILL_RECEIVE_DT = "skillReceiveDt";
    public static final String SKILL_VALID_START_DT = "skillValidStartDt";
    public static final String SKILL_VALID_END_DT = "skillValidEndDt";
    public static final String RELATIVE_BIRTHDAY = "relativeBirthday";
    public static final String CONTACT_IS_PRIMARY = "contactIsPrimary";
    public static final String SIGNATURE = "signature";

    // ==== 紧急联系人 / 家庭成员 (多行段内键) ====
    public static final String CONTACT_NAME = "contactName";
    public static final String CONTACT_RELATIONSHIP = "contactRelationship";
    public static final String CONTACT_PHONE = "contactPhone";
    public static final String CONTACT_ADDRESS = "contactAddress";
    public static final String RELATIVE_NAME = "relativeName";
    public static final String RELATIVE_RELATION = "relativeRelation";
    public static final String RELATIVE_MOBILE = "relativeMobile";
    public static final String RELATIVE_COMPANY = "relativeCompany";
    public static final String RELATIVE_JOB_TITLE = "relativeJobTitle";

    // ==== 多行段号 (与 PersonnelEntrySignTexts 的 sort 对应) ====
    public static final String BLOCK_EDUCATION = "5";
    public static final String BLOCK_WORK = "6";
    public static final String BLOCK_EMERGENCY = "7";
    public static final String BLOCK_FAMILY = "8";

    // ==== 登记链接 ====
    public static final String PATH_TEMPLATE = "/entry/%s";
    public static final String UUID_SEPARATOR = "-";

    private PersonnelEntryFormKeys() {
    }
}
