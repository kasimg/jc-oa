package com.jc.oa.hros.personnel;

/**
 * 全量编辑请求键面 (原站 PUT /v1/employee/update/ 的 40 键探测面 + 六块详情可编辑键;
 * 派生键/单据键 work_status/formal_dt/leave_date/age/work_age 一律不收: 状态只随单据流转)。
 * 键名照原站下划线口径, 自定义字段 field_ 前缀动态键不在此列。
 */
public final class PersonnelUpdateTexts {

    // ==== 身份 ====
    public static final String K_ID = "id";
    public static final String K_EMP_NAME = "emp_name";
    public static final String K_HEAD_IMG_URL = "head_img_url";
    public static final String K_IS_INCORRECT = "is_incorrect";
    public static final String K_REMARK = "remark";

    // ==== 任职 (组 10) ====
    public static final String K_EMP_NO = "emp_no";
    public static final String K_WORK_TYPE = "work_type";
    public static final String K_CAPACITY = "capacity";
    public static final String K_MAJOR_REPORT_LEADER_TYPE = "major_report_leader_type";
    public static final String K_MAJOR_REPORT_LEADER_ID = "major_report_leader_id";
    public static final String K_CONTRACT_COMPANY_NAME = "contract_company_name";
    public static final String K_DEP_ID = "dep_id";
    public static final String K_JOB_TITLE_ID = "job_title_id";
    public static final String K_JOB_POSITION_ID = "job_position_id";
    public static final String K_JOB_LEVEL_ID = "job_level_id";
    public static final String K_WORK_PLACE_ID = "work_place_id";
    public static final String K_FULL_WORK_PLACE = "full_work_place";
    public static final String K_WORK_CITY_NAME = "work_city_name";
    public static final String K_ATTENDANCE_NO = "attendance_no";
    public static final String K_WORK_HOUR = "work_hour";
    public static final String K_OPENID = "openid";
    public static final String K_RECRUIT = "recruit";
    public static final String K_EMP_FN = "emp_fn";
    public static final String K_EMP_FILE_REMARK = "emp_file_remark";
    public static final String K_PROBATION = "probation";
    public static final String K_HIRE_DATE = "hire_date";

    // ==== 基本信息 (组 20) ====
    public static final String K_NICKNAME = "nickname";
    public static final String K_NAMEUSED = "nameused";
    public static final String K_EMP_ENG_NAME = "emp_eng_name";
    public static final String K_CREDENTIALS_TYPE = "credentials_type";
    public static final String K_CREDENTIALS_NO = "credentials_no";
    public static final String K_CREDENTIALS_EFFECTIVE_DATE = "credentials_effective_date";
    public static final String K_SEX = "sex";
    public static final String K_BIRTHDAY = "birthday";
    public static final String K_BORN_DATE = "born_date";
    public static final String K_BIRTHDAY_IN_LUNAR = "birthday_in_lunar";
    public static final String K_IS_MARRIED = "is_married";
    public static final String K_HAS_CHILDREN = "has_children";
    public static final String K_COUNTRY = "country";
    public static final String K_NATION = "nation";
    public static final String K_POLITICS_STATUS = "politics_status";
    public static final String K_NATIVE_CITY_NAME = "native_city_name";
    public static final String K_ACCOUNT_CITY_NAME = "account_city_name";
    public static final String K_ACCOUNT_TYPE = "account_type";
    public static final String K_ACCOUNT_ADDRESS = "account_address";
    public static final String K_FIRST_WORK_DATE = "first_work_date";
    public static final String K_BLOOD = "blood";
    public static final String K_CLOTHING_SIZE = "clothing_size";
    public static final String K_HEIGHT = "height";
    public static final String K_WEIGHT = "weight";
    public static final String K_HEALTH_STATUS = "health_status";
    public static final String K_HOBBY = "hobby";
    public static final String K_STRENGTHS = "strengths";
    public static final String K_IS_VETERAN = "is_veteran";
    public static final String K_HEALTH_PIC_END_DT = "health_pic_end_dt";
    public static final String K_CONSTELLATION = "constellation";

    // ==== 联系 (组 30) ====
    public static final String K_MOBILE = "mobile";
    public static final String K_QQ = "qq";
    public static final String K_WECHAT = "wechat";
    public static final String K_EMAIL = "email";
    public static final String K_WORK_TEL = "work_tel";
    public static final String K_EXTENSION = "extension";
    public static final String K_WORK_EMAIL = "work_email";
    public static final String K_RESIDENTIAL_ADDRESS = "residential_address";
    public static final String K_WEWORK_USER_ID = "wework_user_id";

    // ==== 其他信息 (工资卡/社保公积金; 原站键拼写照样本 030) ====
    public static final String K_BANK = "bank";
    public static final String K_BANK_CITY_NAME = "bank_city_name";
    public static final String K_BANK_NAME = "bank_name";
    public static final String K_WAGE_CARD_NO = "wage_card_no";
    public static final String K_SOCIAL_SECURITY_PC_NO = "socical_security_pc_no";
    public static final String K_HOUSING_FUND_NO = "housing_fund_no";
    public static final String K_IS_FIRST_SOCIALSECURITY = "is_first_socialsecurity";
    public static final String K_IS_FIRST_HOUSINGFUND = "is_first_housingfund";

    // ==== 引用校验文案 ====
    public static final String LBL_DEPARTMENT = "部门";
    public static final String LBL_POSITION = "岗位";
    public static final String LBL_JOB_POSITION = "职务";
    public static final String LBL_JOB_LEVEL = "职级";
    public static final String LBL_WORK_PLACE = "工作地点";
    public static final String LBL_LEADER = "汇报上级";
    public static final String CUSTOM_VALUE_SEP = ",";
    public static final String TRUE_TEXT = "true";
    public static final String FALSE_TEXT = "false";
    public static final String ONE_TEXT = "1";
    public static final String ZERO_TEXT = "0";

    private PersonnelUpdateTexts() {
    }
}
