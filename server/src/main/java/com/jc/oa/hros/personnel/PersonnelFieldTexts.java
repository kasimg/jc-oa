package com.jc.oa.hros.personnel;

/** 员工字段字典/详情块文案 (info/new 五 section、22 组、178 字段; 组 0 = 展示或派生字段)。 */
public final class PersonnelFieldTexts {

    public static final String FIELD_SEP = ":";
    /** 工资社保 section 键 (刀10 角色保密闸的消费键) */
    public static final String SALARY_SECTION = "salary_info";
    /** 可见薪酬节的功能点 (源 = payroll 域 PayrollConstants.ARCHIVE_EDIT_POINT; 跨域常量副本防依赖反向) */
    public static final String SALARY_POINT_ARCHIVE = "payroll.archive.edit";
    public static final int DISPLAY_GROUP = 0;

    /** section 行: section 键:名称 (顺序即 info/new 顺序; tax_declaration 无分组) */
    public static final String[] SECTIONS = {
        "work_info:在职信息",
        "person_info:个人信息",
        "contact_info:联系信息",
        "salary_info:工资社保",
        "tax_declaration:个税申报",
    };

    /** group 行: section 键:组号:组名 (顺序即 info/new 组顺序) */
    public static final String[] GROUPS = {
        "work_info:10:在职信息",
        "work_info:11:员工状态",
        "work_info:68:实习信息",
        "work_info:17:离职信息",
        "work_info:15:任职记录",
        "work_info:16:奖惩记录",
        "work_info:69:考察期信息",
        "work_info:70:退休信息",
        "work_info:12:档案信息",
        "person_info:20:基本信息",
        "person_info:21:教育经历",
        "person_info:51:工作经历",
        "person_info:57:语言能力",
        "person_info:56:工作技能",
        "person_info:52:职称",
        "person_info:53:证书/证件",
        "person_info:54:培训经历",
        "contact_info:30:联系信息",
        "contact_info:31:紧急联系人",
        "contact_info:32:家庭成员",
        "salary_info:40:工资卡信息",
        "salary_info:41:社保公积金信息",
    };

    /** field 行: 字段键:字段名:控件码:组号 */
    public static final String[] FIELDS = {
        "emp_no:工号:1:10",
        "contract_company_name:合同公司:6:10",
        "dep_name:部门:6:10",
        "capacity:身份:4:10",
        "sub_dep:兼任:20:10",
        "major_report_leader_id:汇报上级:18:10",
        "job_position_name:职务:6:10",
        "emp_job_title_group_name:岗位类别:5:10",
        "job_title_name:岗位:6:10",
        "job_grade_name:职等:6:10",
        "job_level_name:职级:6:10",
        "work_place_name:工作地点:6:10",
        "full_work_place:详细工作地址:7:10",
        "work_city_name:工作城市:15:10",
        "attendance_no:考勤编号:1:10",
        "work_hour:工时制度:5:10",
        "openid:OA编码:1:10",
        "recruit:招聘渠道:21:10",
        "work_type:工作性质:5:11",
        "work_status:员工状态:5:11",
        "hire_date:入职日期:3:11",
        "probation:试用期:5:11",
        "formal_dt:转正日期:3:11",
        "work_start_date:司龄开始日期:3:11",
        "work_age:司龄:1:11",
        "intern_total_time:实习期:5:68",
        "intern_end_dt:实习到期日:3:68",
        "intern_content:实习内容:7:68",
        "intern_tutor_name:实习导师:18:68",
        "intern_remark:实习备注:7:68",
        "intern_assess:实习评价:7:68",
        "intern_approval_no:审批编号:1:68",
        "leave_date:离职日期:3:17",
        "leave_apply_date:离职申请日期:3:17",
        "salary_settlement_date:薪资结算日:3:17",
        "leave_reason_text:离职原因:6:17",
        "leave_reason_desc:离职原因说明:1:17",
        "leave_remark:离职备注:7:17",
        "leave_direction:离职去向:7:17",
        "start_dt:任职开始日期:3:15",
        "end_dt:任职结束日期:3:15",
        "dep_id:部门:6:15",
        "job_title_id:岗位:6:15",
        "career_report_leader_name:汇报上级:1:15",
        "career_job_position_name:职务:6:15",
        "job_level_id:职级:6:15",
        "career_job_grade_name:职等:1:15",
        "career_work_type:工作性质:5:15",
        "contract_company_id:合同公司:6:15",
        "work_place_id:工作地点:6:15",
        "career_remark:任职备注:7:15",
        "award_type:奖励/惩罚:5:16",
        "award_tag:奖惩类别:5:16",
        "award_dt:奖惩日期:3:16",
        "name:奖惩内容:1:16",
        "amount:奖惩金额:1:16",
        "reason:奖惩原因:1:16",
        "remark:奖惩备注:7:16",
        "investigation_start_dt:考察开始日期:3:69",
        "investigation_end_dt:考察结束日期:3:69",
        "investigation_info:考察内容:7:69",
        "investigation_result:考察结果:4:69",
        "investigation_remark:考察备注:7:69",
        "is_retire:是否已退休:19:70",
        "retire_date:退休日期:3:70",
        "retire_desc:退休备注:7:70",
        "emp_fn:档案编号:1:12",
        "emp_file_remark:档案备注:1:12",
        "emp_name:姓名:1:20",
        "nickname:别名:1:20",
        "nameused:曾用名:1:20",
        "emp_eng_name:英文名:1:20",
        "credentials_type:证件类型:5:20",
        "credentials_no:证件号码:1:20",
        "credentials_effective_date:身份证有效期:3:20",
        "sex:性别:4:20",
        "birthday:生日:12:20",
        "born_date:出生日期:3:20",
        "age:年龄:2:20",
        "is_married:是否已婚:5:20",
        "has_children:是否已育:19:20",
        "country:国家地区:5:20",
        "nation:民族:5:20",
        "politics_status:政治面貌:5:20",
        "native_city_name:籍贯:17:20",
        "account_city_name:户籍城市:17:20",
        "account_type:户口性质:5:20",
        "account_address:户籍地址:1:20",
        "first_work_date:参加工作时间:3:20",
        "service_age:工龄:1:20",
        "blood:血型:1:20",
        "clothing_size:服装尺寸:1:20",
        "health_status:健康状况:1:20",
        "health_pic_end_dt:健康证有效期:3:20",
        "education:学历:5:21",
        "school:毕业院校:21:21",
        "profession:毕业专业:1:21",
        "enrollment_dt:教育开始时间:8:21",
        "graduation_dt:教育结束时间:8:21",
        "learning_style:学习形式:5:21",
        "certificate_no:毕业证书编号:1:21",
        "degree:学位类型:5:21",
        "degree_title:学位名称:1:21",
        "degree_no:学位证书编号:1:21",
        "is_primary:是否最高学历:19:21",
        "edu_remark:教育备注:7:21",
        "work_name:工作单位:1:51",
        "work_duty:职务:1:51",
        "work_start_dt:工作开始时间:3:51",
        "work_end_dt:工作结束时间:3:51",
        "referee:证明人:1:51",
        "referee_tel:证明人联系电话:1:51",
        "work_leave_reason:离职原因:1:51",
        "work_leave_salary:离职薪资:1:51",
        "work_remark:工作备注:7:51",
        "language_name:语种:1:57",
        "language_degree:掌握程度:5:57",
        "language_remark:备注:7:57",
        "work_skill_name:技能名称:1:56",
        "work_skill_degree:掌握程度:5:56",
        "work_skill_remark:备注:7:56",
        "professional_title_name:职称名称:1:52",
        "professional_rank:职称级别:5:52",
        "professional_title_receive_dt:职称获得时间:1:52",
        "professional_rating_agency:职称评定机构:1:52",
        "professional_certificate_no:职称证书编号:1:52",
        "professional_is_primary:是否最高职称:19:52",
        "professional_title_remark:职称备注:7:52",
        "skill_certificate_type:证书/证件类型:6:53",
        "skill_name:证书名称:1:53",
        "skill_rank:级别:1:53",
        "skill_profession:专业:1:53",
        "skill_issue_agency:发证机构:1:53",
        "skill_receive_dt:发证日期:3:53",
        "skill_valid_start_dt:有效期起始日:3:53",
        "skill_valid_end_dt:有效期到期日:3:53",
        "recheck_effective_date:复审到期日:3:53",
        "skill_certificate_no:证书/证件编号:1:53",
        "skill_remark:证件备注:7:53",
        "training_name:培训名称:1:54",
        "training_institution:培训单位:1:54",
        "training_start_dt:培训开始时间:3:54",
        "training_end_dt:培训结束时间:3:54",
        "training_date:培训时间:1:54",
        "training_total_time:培训总学时:1:54",
        "training_grade:培训成绩:1:54",
        "training_certificate:培训证书名称:1:54",
        "training_certificate_no:培训证书编号:1:54",
        "training_remark:培训备注:7:54",
        "mobile:手机号码:1:30",
        "qq:QQ号:1:30",
        "wechat:微信号:1:30",
        "email:个人邮箱:1:30",
        "work_tel:工作电话:1:30",
        "extension:分机号:1:30",
        "work_email:工作邮箱:1:30",
        "residential_address:现居住地:7:30",
        "wework_user_id:企业微信帐号:1:30",
        "contact_name:联系人姓名:1:31",
        "contact_relationship:关系:1:31",
        "contact_phone:联系人电话:1:31",
        "contact_address:联系人地址:1:31",
        "contact_is_primary:是否为主要联系人:19:31",
        "relative_name:成员姓名:1:32",
        "relative_relation:关系:21:32",
        "relative_company:工作单位:1:32",
        "relative_job_title:任职职位:1:32",
        "relative_birthday:出生年月:1:32",
        "relative_mobile:成员电话:1:32",
        "relative_education:成员文化程度:5:32",
        "wage_card_no:工资卡卡号:1:40",
        "bank_city_name:工资卡开户城市:15:40",
        "bank_name:银行名称:5:40",
        "bank:工资卡开户行:1:40",
        "is_first_socialsecurity:是否本地首次缴纳社保:19:41",
        "is_first_housingfund:是否本地首次缴纳公积金:19:41",
        "socical_security_pc_no:个人社保账号:1:41",
        "housing_fund_no:个人公积金账号:1:41",
    };

    /** 详情六块 (block 键/标题, 顺序即 details 接口返回顺序) */
    public static final String BLOCK_BASE = "base_info";
    public static final String BLOCK_WORK = "work_info";
    public static final String BLOCK_PERSONAL = "personal_info";
    public static final String BLOCK_CONTACT = "contact_info";
    public static final String BLOCK_OTHER = "other_info";
    public static final String BLOCK_TAX = "tax_info";
    public static final String[] BLOCK_TITLES = {
        "base_info:基本信息", "work_info:在职信息", "personal_info:个人信息",
        "contact_info:联系信息", "other_info:其他信息", "tax_info:个税申报",
    };

    public static final String CUSTOM_BLOCK_TITLE = "自定义信息";

    /** 已关闭组 (原站 closed_groups 基线只有「与本公司员工关系」) */
    public static final String CLOSED_GROUP_TITLE = "与本公司员工关系";
    public static final String CLOSED_GROUP_DESC =
            "员工是否有亲朋好友在本公司及关联公司上班，记录每个人的姓名、任职单位和联系方式等，支持多条信息。如不需要可禁用";

    /** 布尔/空值/试用期/年龄/司龄文案模板 (String.format 的模板单源, 调用点零拼接) */
    public static final String YES = "是";
    public static final String NO = "否";
    public static final String EMPTY_TEXT = "";
    public static final String PROBATION_NONE = "无试用期";
    public static final String PROBATION_MONTHS = "%d个月";
    public static final String GROUP_FALLBACK = "分组%d";
    public static final String AGE_YEARS = "%d岁";
    public static final String SERVICE_DAYS = "%d天";
    public static final String SERVICE_MONTHS = "%d个月";
    public static final String SERVICE_YEARS = "%d年";
    public static final int SERVICE_DAYS_LIMIT = 30;
    public static final int SERVICE_MONTHS_LIMIT = 12;

    /** 编辑表单字段组 (edit_info 只启用在职/基本/联系三组; 组 13 关闭) */
    public static final String EDIT_GROUP_WORK_TITLE = "在职信息";
    public static final String EDIT_GROUP_BASIC_TITLE = "基本信息";
    public static final String EDIT_GROUP_CONTACT_TITLE = "联系信息";
    public static final int EDIT_GROUP_WORK = 10;
    public static final int EDIT_GROUP_BASIC = 20;
    public static final int EDIT_GROUP_CONTACT = 30;
    public static final int CLOSED_GROUP_ID = 13;

    public static final String SHEET_EMPLOYEE = "花名册";
    public static final String SHEET_ERROR = "错误明细";
    public static final String EXPORT_NAME = "%s企业-花名册导出_%s.xlsx";
    public static final String ERROR_NAME = "%s-导入错误明细_%s.xlsx";
    public static final String COMPANY_FALLBACK = "公司";
    public static final String ERROR_COL_LINE = "行号";
    public static final String ERROR_COL_REASON = "错误原因";
    public static final String[] ERROR_HEADERS = {ERROR_COL_LINE, ERROR_COL_REASON};

    private PersonnelFieldTexts() {
    }
}
