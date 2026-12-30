package com.jc.oa.hros.personnel;

/**
 * 花名册列设置文案 (action=employee)。
 * 三段口径照原站: system_fields 62 条 (不含默认六列与默认附加八列)、selected_fields 14 条
 * (六固定列 + 八默认列, 完整对象)、custom_fields 另算。行内用 | 分隔。
 */
public final class PersonnelHeaderTexts {

    public static final String HEADER_SEP = "|";
    public static final String SELECTED_SEP = ",";
    public static final String FIXED_TRUE = "true";
    public static final String FIXED_FALSE = "false";

    /** 默认选中的列 (原始顺序即展示顺序) */
    public static final String[] DEFAULT_SELECTED_KEYS = {
        "head_img_url", "emp_name", "probation", "leave_date", "leave_type_text", "leave_reason_text", "emp_no",
        "dep_name", "job_title_name", "work_type", "hire_date", "credentials_type", "credentials_no", "mobile",
    };

    /** 常驻首列: 键|列名|业务|控件码|固定|停靠|组号|宽|提示 (前 6 列恒在最前) */
    public static final String[] FIXED_FIELDS = {
        "head_img_url|头像|avatar|1|false|left|0|40|false",
        "emp_name|姓名|name|1|true|left|0|100|false",
        "probation|试用期|meta|1|true||0|100|false",
        "leave_date|离职日期|date|1|true||0|140|false",
        "leave_type_text|离职类型|text|1|true||0|80|false",
        "leave_reason_text|离职原因|text|1|true||0|140|true",
    };

    /** 默认选中但不在 62 系统字段内的 8 列: 键|列名|业务|控件码|固定|停靠|组号|宽|提示 */
    public static final String[] SELECTED_FIELDS = {
        "emp_no|工号|text|1|false||10|140|true",
        "dep_name|部门|meta|6|false||10|200|true",
        "job_title_name|岗位|meta|6|false||10|140|true",
        "work_type|工作性质|meta|5|false||11|100|false",
        "hire_date|入职日期|date|3|false||11|140|false",
        "credentials_type|证件类型|meta|5|false||20|100|false",
        "credentials_no|证件号码|text|1|false||20|200|true",
        "mobile|手机号码|text|1|false||30|140|true",
    };

    /** 62 系统字段行: 键|列名|控件码|业务|组号|宽|提示 (顺序照原站列头) */
    public static final String[] HEADER_FIELDS = {
        "dep_name1|一级部门|6|text|0|140|true",
        "dep_name2|二级部门|6|text|0|140|true",
        "dep_name3|三级部门|6|text|0|140|true",
        "job_position_name|职务|6|meta|10|140|true",
        "job_level_name|职级|6|meta|10|80|true",
        "job_grade_name|职等|6|meta|10|80|true",
        "emp_job_title_group_name|岗位类别|1|meta|0|140|true",
        "major_report_leader_id|汇报上级|18|meta|10|140|true",
        "work_city_name|工作城市|15|area|10|140|false",
        "work_place_name|工作地点|6|meta|10|200|true",
        "contract_company_name|合同公司|6|meta|10|200|true",
        "attendance_no|考勤编号|1|text|10|100|false",
        "work_hour|工时制度|5|meta|10|100|false",
        "recruit|招聘渠道|21|text|10|140|false",
        "work_status|员工状态|5|meta|11|100|false",
        "formal_dt|转正日期|3|date|11|200|false",
        "work_age|司龄|1|text|0|140|true",
        "emp_fn|档案编号|1|text|12|100|false",
        "nickname|别名|1|text|20|100|false",
        "emp_eng_name|英文名|1|text|20|140|true",
        "credentials_effective_date|身份证有效期|3|text|20|140|false",
        "sex|性别|4|meta|20|80|false",
        "birthday|生日|12|date|0|200|false",
        "age|年龄|2|text|20|80|false",
        "is_married|是否已婚|5|meta|20|80|false",
        "has_children|是否已育|19|meta|20|80|false",
        "country|国家地区|5|meta|20|100|false",
        "nation|民族|5|meta|20|80|false",
        "politics_status|政治面貌|5|meta|20|100|false",
        "native_city_name|籍贯|17|area|20|140|false",
        "account_city_name|户籍城市|17|area|20|140|true",
        "account_address|户籍地址|1|text|20|200|true",
        "first_work_date|参加工作时间|3|date|20|140|false",
        "service_age|工龄|1|text|0|140|true",
        "health_status|健康状况|1|text|20|100|false",
        "email|个人邮箱|1|text|30|200|true",
        "work_tel|工作电话|1|text|30|140|false",
        "extension|分机号|1|text|30|100|false",
        "work_email|工作邮箱|1|text|30|200|true",
        "residential_address|现居住地|7|textarea|30|200|true",
        "wage_card_no|工资卡卡号|1|text|40|200|true",
        "bank_city_name|工资卡开户城市|15|area|40|140|false",
        "bank_name|银行名称|5|meta|40|140|true",
        "bank|工资卡开户行|1|text|40|140|true",
        "socical_security_pc_no|个人社保账号|1|text|41|180|true",
        "housing_fund_no|个人公积金账号|1|text|41|180|true",
        "label_name|标签|1|label|0|260|false",
        "birthday_year|出生年份|2|text|0|100|false",
        "account_type|户口性质|5|meta|20|100|false",
        "ov_education|最高学历|5|meta|62|140|false",
        "ov_school|毕业院校|21|text|62|200|true",
        "ov_profession|毕业专业|1|text|62|140|true",
        "ov_graduation_dt|毕业时间|8|text|62|160|false",
        "ov_degree|学位类型|5|meta|62|80|false",
        "ov_contract_type|现合同类型|5|meta|66|140|false",
        "ov_contract_start_dt|现合同开始日期|3|date|66|160|false",
        "ov_contract_end_dt|现合同结束日期|3|date|66|160|false",
        "ov_contract_year|现合同期限|5|meta|66|100|false",
        "ov_contract_company_name|现合同签约公司|5|meta|66|200|true",
        "ov_contract_sign_num|合同签订次数|2|text|66|140|false",
        "ov_learning_style|学习形式|5|meta|62|100|false",
        "remark|备注|7|textarea|0|200|true",
    };

    private PersonnelHeaderTexts() {
    }
}
