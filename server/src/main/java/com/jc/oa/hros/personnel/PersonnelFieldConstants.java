package com.jc.oa.hros.personnel;

import java.util.Set;

/**
 * 人事字段层常量 (花名册 tab 码 / 自定义字段 / 列头 / 详情块 / 导入导出; 红线 C21 字面量单源)。
 * tab 码照探测: 20 走用工性质而非在职状态, 10 是试用期将满 30 天, 19 是信息异常标记。
 */
public final class PersonnelFieldConstants {

    // ==== 花名册 tab 码 (roster type) ====
    public static final int TYPE_WAIT_ENTRY = -1;
    public static final int TYPE_GIVE_UP = -2;
    public static final int TYPE_PROBATION = 1;
    public static final int TYPE_ON_DUTY = 2;
    public static final int TYPE_PRE_LEAVE = 3;
    public static final int TYPE_LEFT = 4;
    public static final int TYPE_FORMAL = 7;
    public static final int TYPE_SOON_FORMAL = 10;
    public static final int TYPE_ABNORMAL = 19;
    public static final int TYPE_FULL_TIME = 20;

    /** 即将转正窗口 (试用期满前 30 天) */
    public static final int SOON_FORMAL_DAYS = 30;

    /** 在册口径 (试用/正式/待离职; type 缺省) */
    public static final String ROSTER_ALL_SQL = "work_status in (1, 2, 3)";
    /** 即将转正口径 (入职日 + 试用月数 落在未来 30 天内) */
    public static final String ROSTER_SOON_FORMAL_SQL =
            "work_status = 1 and hire_date is not null and probation_months > 0"
                    + " and hire_date + (probation_months * interval '1 month')"
                    + " between current_date and current_date + interval '30 days'";

    // ==== 自定义字段 ====
    public static final String CUSTOM_KEY_PREFIX = "field_";
    public static final String CUSTOM_KEY_FORMAT = "field_%06d";
    public static final String CUSTOM_KEY_REGEX = "^field_\\d{6}$";
    public static final int CUSTOM_KEY_MOD = 1_000_000;
    public static final int FIELD_NAME_MAX = 100;
    public static final int FIELD_REFERENCE_MAX = 1000;
    public static final int FIELD_MAX_LENGTH = 100;
    public static final int FIELD_ORDER_DEFAULT = 999;
    public static final int GROUP_WORK = 10;
    public static final int GROUP_BASIC = 20;
    public static final int GROUP_CONTACT = 30;
    public static final Set<Integer> CUSTOM_GROUPS = Set.of(GROUP_WORK, GROUP_BASIC, GROUP_CONTACT);
    public static final String FIELD_KEY_SEP = ",";

    // ==== 列头 ====
    public static final String KEY_HEAD_IMG_URL = "head_img_url";
    public static final String KEY_EMP_NAME = "emp_name";
    public static final String KEY_PROBATION = "probation";
    public static final String KEY_LEAVE_DATE = "leave_date";
    public static final String KEY_LEAVE_TYPE_TEXT = "leave_type_text";
    public static final String KEY_LEAVE_REASON_TEXT = "leave_reason_text";
    public static final String HEADER_ACTION_EMPLOYEE = "employee";
    public static final String BUSINESS_TEXT = "text";
    public static final Set<String> PINNED_HEADER_KEYS = Set.of(KEY_HEAD_IMG_URL, KEY_EMP_NAME,
            KEY_PROBATION, KEY_LEAVE_DATE, KEY_LEAVE_TYPE_TEXT, KEY_LEAVE_REASON_TEXT);
    public static final String FIXED_LEFT = "left";
    public static final String FIXED_NONE = "";
    public static final int HEADER_DEFAULT_WIDTH = 140;
    public static final String WIDTH_TYPE_FIXED = "fixed";
    public static final String WIDTH_TYPE_NONE = "";

    // ==== 详情块 (六块; 其余块名/标题在 PersonnelFieldTexts) ====
    public static final int BLOCK_BASE = 0;
    public static final int BLOCK_WORK = 1;
    public static final int BLOCK_PERSONAL = 2;
    public static final int BLOCK_CONTACT = 3;
    public static final int BLOCK_OTHER = 4;
    public static final int BLOCK_TAX = 5;
    public static final String[] BLOCK_KEYS = {
        PersonnelFieldTexts.BLOCK_BASE, PersonnelFieldTexts.BLOCK_WORK,
        PersonnelFieldTexts.BLOCK_PERSONAL, PersonnelFieldTexts.BLOCK_CONTACT,
        PersonnelFieldTexts.BLOCK_OTHER, PersonnelFieldTexts.BLOCK_TAX,
    };
    public static final String BLOCK_VALUE_SEP = "、";

    // ==== 高级搜索 ====
    public static final String OP_CONTAINS = "contains";
    public static final String OP_EQ = "eq";
    public static final String OP_GTE = "gte";
    public static final String OP_LTE = "lte";
    public static final Set<String> SEARCH_OPS = Set.of(OP_CONTAINS, OP_EQ, OP_GTE, OP_LTE);

    // 可搜索系统字段键 (三档: 文本 contains/eq, 数值 eq/gte/lte, 日期 eq/gte/lte)
    public static final String KEY_EMP_NO = "emp_no";
    public static final String KEY_MOBILE = "mobile";
    public static final String KEY_EMAIL = "email";
    public static final String KEY_NICKNAME = "nickname";
    public static final String KEY_CREDENTIALS_NO = "credentials_no";
    public static final String KEY_WORK_TEL = "work_tel";
    public static final String KEY_ATTENDANCE_NO = "attendance_no";
    public static final String KEY_REMARK = "remark";
    public static final String KEY_SEX = "sex";
    public static final String KEY_WORK_STATUS = "work_status";
    public static final String KEY_WORK_TYPE = "work_type";
    public static final String KEY_DEPARTMENT_ID = "department_id";
    public static final String KEY_POSITION_ID = "position_id";
    public static final String KEY_JOB_POSITION_ID = "job_position_id";
    public static final String KEY_JOB_LEVEL_ID = "job_level_id";
    public static final String KEY_WORK_PLACE_ID = "work_place_id";
    public static final String KEY_CREDENTIALS_TYPE = "credentials_type";
    public static final String KEY_PROBATION_MONTHS = "probation_months";
    public static final String KEY_HIRE_DATE = "hire_date";
    public static final String KEY_FORMAL_DT = "formal_dt";
    public static final String KEY_BIRTHDAY = "birthday";
    public static final String KEY_FIRST_WORK_DATE = "first_work_date";
    public static final Set<String> SEARCH_TEXT_KEYS = Set.of(KEY_EMP_NAME, KEY_EMP_NO, KEY_MOBILE,
            KEY_EMAIL, KEY_NICKNAME, KEY_CREDENTIALS_NO, KEY_WORK_TEL, KEY_ATTENDANCE_NO, KEY_REMARK);
    public static final Set<String> SEARCH_NUMBER_KEYS = Set.of(KEY_SEX, KEY_WORK_STATUS, KEY_WORK_TYPE,
            KEY_DEPARTMENT_ID, KEY_POSITION_ID, KEY_JOB_POSITION_ID, KEY_JOB_LEVEL_ID, KEY_WORK_PLACE_ID,
            KEY_CREDENTIALS_TYPE, KEY_PROBATION_MONTHS);
    public static final Set<String> SEARCH_DATE_KEYS = Set.of(KEY_HIRE_DATE, KEY_FORMAL_DT,
            KEY_BIRTHDAY, KEY_FIRST_WORK_DATE);
    public static final String SEARCH_LIKE_FORMAT = "%%%s%%";
    public static final String SEARCH_CUSTOM_LIKE_SQL =
            "id in (select v.employee_id from hros_emp_field_value v"
                    + " where v.field_key = {0} and v.field_value like {1} and v.deleted = false)";
    public static final String SEARCH_CUSTOM_EQ_SQL =
            "id in (select v.employee_id from hros_emp_field_value v"
                    + " where v.field_key = {0} and v.field_value = {1} and v.deleted = false)";

    // ==== 导入导出 ====
    public static final String EXT_XLSX = "xlsx";
    public static final String EXT_XLS = "xls";
    public static final String EXT_SEPARATOR = ".";
    public static final Set<String> IMPORT_EXTS = Set.of(EXT_XLSX, EXT_XLS);
    public static final long IMPORT_MAX_BYTES = 10L * 1024 * 1024;
    public static final int IMPORT_MAX_ROWS = 1000;
    /** 导入模式: 1 新增 (逐行建档, 落待入职) / 2 按工号更新 (命中才改, 未命中该行报错) */
    public static final int IMPORT_MODE_ADD = 1;
    public static final int IMPORT_MODE_UPDATE = 2;
    public static final String DIR_EXPORT = "personnel-export";
    public static final String EXPORT_PATH_REGEX =
            "^personnel-export/\\d{6}/[0-9a-f]{12}_[A-Za-z0-9_\\-\\p{IsHan}]{1,120}\\.xlsx$";
    public static final String EXPORT_URL_TEMPLATE = "/api/personnel/export/download?path=%s";
    public static final String EXPORT_PATH_PARAM = "path";
    public static final String EXPORT_UNTITLED = "file";
    public static final String FILE_NAME_REL_TEMPLATE = "%s/%s/%s_%s.%s";
    public static final String FILE_NAME_UNSAFE_REGEX = "[\\\\/:*?\"<>|\\s\\p{Cntrl}]";
    public static final String FILE_NAME_REPLACEMENT = "_";
    public static final String FILE_UUID_DASH = "-";
    public static final String MIME_XLSX =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private PersonnelFieldConstants() {
    }
}
