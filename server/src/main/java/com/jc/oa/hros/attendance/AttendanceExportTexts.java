package com.jc.oa.hros.attendance;

/**
 * 考勤导出文件存储词表 (V149, 定义文件本体豁免 红线 C21):
 * 路径正则/目录段/文件名清洗/防穿越文案 单源 (照 PersonnelFieldConstants 形)。
 */
public final class AttendanceExportTexts {

    /** 导出文件路径形状公共后缀 (yyyyMM/12hex_安全原名.xlsx|csv) */
    public static final String EXPORT_FILE_SUFFIX_REGEX =
            "\\d{6}/[0-9a-f]{12}_[A-Za-z0-9\\u4e00-\\u9fa5._-]+\\.(xlsx|csv)$";
    /** 导出文件路径形状 (attendance-export/yyyyMM/12hex_安全原名.xlsx|csv; V199 起月报出 xlsx, csv 形状保留兼容历史文件下载) */
    public static final String EXPORT_PATH_REGEX =
            "^attendance-export/" + EXPORT_FILE_SUFFIX_REGEX;
    /** 基地导出文件路径形状 (绑定 base-<baseId>/ 隔离命名空间, 禁止跨基地或总部读取) */
    public static final String BASE_EXPORT_PATH_REGEX =
            "^attendance-export/base-%d/" + EXPORT_FILE_SUFFIX_REGEX;

    /** uuid 连字符 (replace 源) */
    public static final String DASH = "-";
    /** 文件名清洗正则 (保留集之外替换) */
    public static final String SAFE_NAME_REGEX = "[^A-Za-z0-9\u4e00-\u9fa5._-]";
    /** 文件名清洗保留集之外替换符 */
    public static final String SAFE_NAME_REPLACE = "_";

    /** 目录段 (yyyyMM 前缀) */
    public static final String DIR_EXPORT = "attendance-export";

    /** 防穿越/非法路径文案 */
    public static final String TEXT_PATH_TRAVERSAL = "路径穿越拒绝";
    public static final String TEXT_PATH_INVALID = "非法下载路径";

    // ==== 月报导出词表 (V149; 2026-11-14 自 AttendanceConstants 迁入防超 300 行) ====
    /** 月报 CSV 表头单源 */
    public static final String EXPORT_MONTHLY_HEADER =
            "员工,年月,应出勤,实出勤,迟到次数,迟到分钟,早退次数,早退分钟,缺卡,旷工,请假,加班次数,确认状态";
    public static final String EXPORT_MONTH_FORMAT = "%02d";
    public static final String EXPORT_MONTH_SEP = "-";
    public static final String EXPORT_NAME_TEMPLATE = "考勤月报_%d-%s.csv";
    public static final String EXPORT_URL_PREFIX = "/api/attendance/monthly/export/download?path=";
    public static final String BASE_EXPORT_URL_TEMPLATE =
            "/api/base-operating/attendance/monthly/export/download?baseId=%d&path=%s";
    public static final String EXPORT_REL_TEMPLATE = "attendance-export/%s/%s_%s.csv";
    /** CSV 词 (组装已收编 common/sheet/CsvUtils): 分隔符/空字段 (BOM/引号/换行归 OaConstants.CSV_*) */
    public static final String CSV_SEP = ",";
    public static final String CSV_EMPTY = "";

    private AttendanceExportTexts() {
    }
}
