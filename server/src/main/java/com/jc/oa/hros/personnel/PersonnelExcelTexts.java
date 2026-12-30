package com.jc.oa.hros.personnel;

/**
 * 人事 Excel 导入导出列名与行级错误文案 (红线 C21 字面量单源)。
 * 表头/别名导出与导入共用一份; 行级错误进错误 Excel 第二列。
 */
public final class PersonnelExcelTexts {

    // ==== 花名册表头 (导入认别名, 导出用正名) ====
    public static final String COL_NAME = "姓名";
    public static final String COL_SEX = "性别";
    public static final String COL_MOBILE = "手机号";
    public static final String COL_EMP_NO = "工号";
    public static final String COL_EMAIL = "邮箱";
    public static final String COL_DEPARTMENT = "部门";
    public static final String COL_POSITION = "岗位";
    public static final String COL_HIRE_DATE = "入职日期";
    public static final String COL_PROBATION = "试用期(月)";
    public static final String COL_REMARK = "备注";
    public static final String COL_WORK_TYPE = "用工性质";
    public static final String[] ROSTER_HEADERS = {COL_NAME, COL_SEX, COL_MOBILE, COL_EMP_NO,
        COL_EMAIL, COL_DEPARTMENT, COL_POSITION, COL_HIRE_DATE, COL_PROBATION, COL_WORK_TYPE,
        COL_REMARK};

    public static final String[] NAME_ALIASES = {COL_NAME, "员工姓名"};
    public static final String[] SEX_ALIASES = {COL_SEX};
    public static final String[] MOBILE_ALIASES = {COL_MOBILE, "手机"};
    public static final String[] EMP_NO_ALIASES = {COL_EMP_NO, "员工编号"};
    public static final String[] EMAIL_ALIASES = {COL_EMAIL, "电子邮箱"};
    public static final String[] DEPARTMENT_ALIASES = {COL_DEPARTMENT, "所属部门"};
    public static final String[] POSITION_ALIASES = {COL_POSITION};
    public static final String[] HIRE_DATE_ALIASES = {COL_HIRE_DATE};
    public static final String[] PROBATION_ALIASES = {COL_PROBATION, "试用期"};
    public static final String[] REMARK_ALIASES = {COL_REMARK};
    public static final String[] WORK_TYPE_ALIASES = {COL_WORK_TYPE, "用工形式"};

    // ==== 性别单元格 (性别枚举码 0=女 / 1=男) ====
    public static final String SEX_MALE_TEXT = "男";
    public static final String SEX_FEMALE_TEXT = "女";
    public static final String SEX_MALE_CODE = "1";
    public static final String SEX_FEMALE_CODE = "0";

    // ==== 行级错误文案 (进错误 Excel) ====
    public static final String MSG_NAME_REQUIRED = "姓名为必填";
    public static final String MSG_SEX_INVALID = "「性别」列只能填写 男/女";
    public static final String MSG_INT_INVALID = "「%s」列须为整数";
    public static final String MSG_DATE_INVALID = "「%s」列日期格式须为 yyyy-MM-dd";
    public static final String MSG_DEPARTMENT_NOT_FOUND = "部门「%s」不存在";
    public static final String MSG_DEPARTMENT_AMBIGUOUS = "部门「%s」存在重名，无法定位";
    public static final String MSG_POSITION_NOT_FOUND = "岗位「%s」不存在";
    public static final String MSG_POSITION_AMBIGUOUS = "岗位「%s」存在重名，无法定位";
    public static final String MSG_WORK_TYPE_INVALID = "「用工性质」列只能填写 全职/实习/兼职/劳务/其他";
    public static final String MSG_EMP_NO_REQUIRED = "更新模式须填写「工号」";
    public static final String MSG_EMP_NO_NOT_FOUND = "工号「%s」不存在，无法更新";
    public static final String MSG_SYSTEM_ERROR = "处理失败：%s";
    public static final String LOG_ROW_FAILED = "人事 Excel 导入行处理失败，行号 {}";

    private PersonnelExcelTexts() {
    }
}
