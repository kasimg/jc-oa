package com.jc.oa.hros.personnel;

/**
 * 员工编辑表单字段键 (原站 edit_info 实测: 组 10/20/30 共 62 键, 顺序照原站;
 * 字典元数据由 {@link PersonnelFieldTexts} 单源提供)。已关闭组 13 只读展示。
 */
public final class PersonnelEditFieldTexts {

    public static final String[] EDIT_WORK_KEYS = {
        "emp_no", "major_report_leader_type", "contract_company_name", "major_report_leader_name", "dep_name", "capacity", "sub_dep",
        "major_report_leader_id", "job_position_name", "emp_job_title_group_name", "job_title_name", "job_grade_name", "job_level_name",
        "work_place_name", "full_work_place", "work_city_name", "attendance_no", "work_hour", "openid", "recruit",
    };

    public static final String[] EDIT_BASIC_KEYS = {
        "emp_name", "nickname", "nameused", "emp_eng_name", "credentials_type", "credentials_no", "credentials_effective_date", "sex", "birthday",
        "born_date", "age", "is_married", "has_children", "birthday_in_lunar", "country", "nation", "politics_status", "native_city_name",
        "account_city_name", "account_type", "account_address", "first_work_date", "service_age", "blood", "clothing_size", "height", "weight",
        "health_status", "hobby", "strengths", "is_veteran", "health_pic_end_dt", "constellation",
    };

    public static final String[] EDIT_CONTACT_KEYS = {
        "mobile", "qq", "wechat", "email", "work_tel", "extension", "work_email", "residential_address", "wework_user_id",
    };

    /** 字段字典未收录、但编辑组里有列的补充字段 (行格式: 键:字段名:控件码:组号) */
    public static final String[] EXTRA_FIELDS = {
        "birthday_in_lunar:农历生日:19:20",
        "height:身高:2:20",
        "weight:体重:2:20",
        "hobby:爱好:1:20",
        "strengths:特长:7:20",
        "is_veteran:是否退伍军人:19:20",
        "constellation:星座:5:20",
        "major_report_leader_type:汇报上级类型:1:10",
        "major_report_leader_name:汇报上级姓名:1:10",
    };

    private PersonnelEditFieldTexts() {
    }
}
