package com.jc.oa.hros.personnel;

/**
 * 员工详情六块 (base/work/personal/contact/other/tax) 的键序与派生文案。
 * 键序照原站探测样本逐字复制 (65/63/56/21/18/5 键), 值由 PersonnelProfileMapping 按同序装配;
 * 路径为本仓动作式风格, 参数沿用原站 emp_id。
 */
public final class PersonnelProfileTexts {

    public static final String PARAM_EMP_ID = "emp_id";
    public static final String BLOCK_BASE = "base";
    public static final String BLOCK_WORK = "work";
    public static final String BLOCK_PERSONAL = "personal";
    public static final String BLOCK_CONTACT = "contact";
    public static final String BLOCK_OTHER = "other";
    public static final String BLOCK_TAX = "tax";
    public static final String UNKNOWN = "未知";
    public static final String EMPTY = "";
    /** 多块共用的原站键名 */
    public static final String KEY_ERRORS = "errors";
    public static final String KEY_WEWORK_USER_ID = "wework_user_id";
    public static final String KEY_OPEN_USER_ID = "open_user_id";
    public static final String KEY_OPENID = "openid";
    public static final String PATH_BASE = "/base-info";
    public static final String PATH_WORK = "/work-info";
    public static final String PATH_PERSONAL = "/personal-info";
    public static final String PATH_CONTACT = "/contact-info";
    public static final String PATH_OTHER = "/other-info";
    public static final String PATH_TAX = "/tax-info";

    /** BASE 块键序 (原站样本 65 键) */
    public static final String[] BASE_KEYS = {
        "age", "area_id", "area_name", "attendance_no", "base_leader_id", "can_cancel_formal",
        "can_cancel_leave", "can_change_probation", "can_change_work_type", "can_confirm_leave",
        "can_do_transfer_job", "can_set_formal", "can_set_join", "can_set_leave", "constellation",
        "contract_company_id", "contract_company_name", "contract_error", "contract_status",
        "credentials_effective_date", "credentials_no", "credentials_type", "dep_id", "dep_name",
        "emp_eng_name", "emp_name", "emp_no", KEY_ERRORS, "formal_dt", "head_img_url", "health_pic_end_dt",
        "hire_date", "housing_fund_no", "id", "in_dep_manager", "is_bound_wechat", "is_secrecy",
        "job_level_id", "job_level_name", "job_position_name", "job_title_id", "job_title_name", "leader_id",
        "leader_name", "leave_date", "leave_prove", "major_report_leader_id", "major_report_leader_name",
        "mobile", "nav", "nickname", "probation", "remark", "sex", "socical_security_pc_no", "sub_dep",
        KEY_WEWORK_USER_ID, "work_age", "work_email", "work_place_id", "work_place_name", "work_status",
        "work_tel", "work_type", "zodiac",
    };

    /** WORK 块键序 (原站样本 63 键) */
    public static final String[] WORK_KEYS = {
        "area_id", "area_name", "attendance_no", "base_leader_id", "capacity", "contract_company_id",
        "contract_company_name", "dep_id", "dep_name", "emp_file_remark", "emp_fn",
        "emp_job_title_group_name", "emp_no", KEY_ERRORS, "formal_dt", "full_work_place", "has_intern",
        "hire_date", "id", "is_retire", "job_grade_name", "job_level_id", "job_level_name",
        "job_position_name", "job_title_id", "job_title_name", "leader_id", "leader_name", "leave_apply_date",
        "leave_date", "leave_direction", "leave_reason", "leave_reason_desc", "leave_reason_text",
        "leave_remark", "leave_type_text", "major_report_leader_id", "major_report_leader_name",
        "major_report_leader_type", KEY_OPEN_USER_ID, KEY_OPENID, "probation", "recruit", "retire_date",
        "retire_desc", "salary_settlement_date", "statutory_retire_date", "sub_dep", KEY_WEWORK_USER_ID,
        "work_age", "work_city_id", "work_city_name", "work_hour", "work_place_city_name", "work_place_id",
        "work_place_name", "work_province_id", "work_province_name", "work_start_date", "work_status",
        "work_town_id", "work_town_name", "work_type",
    };

    /** PERSONAL 块键序 (原站样本 56 键) */
    public static final String[] PERSONAL_KEYS = {
        "account_address", "account_city_id", "account_city_name", "account_province_id",
        "account_province_name", "account_town_id", "account_town_name", "account_type", "age", "birthday",
        "birthday_in_lunar", "birthday_lunar", "blood", "born_date", "certificate_no", "clothing_size",
        "country", "credentials_effective_date", "credentials_no", "credentials_type", "degree", "degree_no",
        "degree_title", "edu_remark", "education", "emp_eng_name", "emp_name", "enrollment_dt", KEY_ERRORS,
        "fete_day", "first_work_date", "graduation_dt", "has_children", "health_pic_end_dt", "health_status",
        "id", "is_married", "is_primary", "learning_style", "nameused", "nation", "native_city_id",
        "native_city_name", "native_province_id", "native_province_name", "native_town_id",
        "native_town_name", "nickname", KEY_OPEN_USER_ID, KEY_OPENID, "politics_status", "profession", "school",
        "service_age", "sex", KEY_WEWORK_USER_ID,
    };

    /** CONTACT 块键序 (原站样本 21 键) */
    public static final String[] CONTACT_KEYS = {
        "contact_address", "contact_is_primary", "contact_name", "contact_phone", "contact_relationship",
        "email", "enable_dt", KEY_ERRORS, "extension", "id", "is_bound_archive", "is_bound_wechat", "mobile",
        KEY_OPEN_USER_ID, KEY_OPENID, "qq", "residential_address", "wechat", KEY_WEWORK_USER_ID, "work_email",
        "work_tel",
    };

    /** OTHER 块键序 (原站样本 18 键) */
    public static final String[] OTHER_KEYS = {
        "bank", "bank_city_id", "bank_city_name", "bank_name", "bank_province_id", "bank_province_name",
        "bank_town_id", "bank_town_name", KEY_ERRORS, "housing_fund_no", "id", "is_first_housingfund",
        "is_first_socialsecurity", KEY_OPEN_USER_ID, KEY_OPENID, "socical_security_pc_no", "wage_card_no",
        KEY_WEWORK_USER_ID,
    };

    /** TAX 块键序 (原站样本 5 键) */
    public static final String[] TAX_KEYS = {
        KEY_ERRORS, "id", KEY_OPEN_USER_ID, KEY_OPENID, KEY_WEWORK_USER_ID,
    };

    /** 生肖 (按农历年近似取公历年; 索引 = (年 - 4) % 12) */
    public static final String[] ZODIACS = {
        "鼠", "牛", "虎", "兔", "龙", "蛇", "马", "羊", "猴", "鸡", "狗", "猪",
    };

    /** 星座 (1 月 1 日起的边界顺序: 摩羯/水瓶/…/射手) */
    public static final String[] CONSTELLATIONS = {
        "摩羯座", "水瓶座", "双鱼座", "白羊座", "金牛座", "双子座",
        "巨蟹座", "狮子座", "处女座", "天秤座", "天蝎座", "射手座",
    };

    /** 每月星座切换日 (当日及之后归下一个星座) */
    public static final int[] CONSTELLATION_CUTOFF_DAYS = {
        20, 19, 21, 20, 21, 22, 23, 23, 23, 24, 23, 22,
    };

    public static final int YEAR_OFFSET = 4;
    public static final int ZODIAC_SIZE = 12;
    public static final int MONTHS_PER_YEAR = 12;

    private PersonnelProfileTexts() {
    }
}
