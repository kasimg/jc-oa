package com.jc.oa.hros.org;

import java.util.Set;

/**
 * 组织域 Excel 批量导入导出常量 (红线 C21: 字面量单源)。
 *
 * <p>契约口径 (与前端约定, 前端二期再接线):</p>
 * <ul>
 *   <li>导出: {@code POST /api/org/department/export}、{@code POST /api/org/position/export}
 *       返回 {@code data:{url}}; url 指向 {@code POST /api/org/export/download?path=...},
 *       同步生成 xlsx、无异步队列 (原站报表导出语义, 文件落本域受控目录)。</li>
 *   <li>导入: 两步 —— ① {@code POST /api/org/import/upload} (multipart, biz 固定 org)
 *       返回 {@code {fileName,filePath,size}}; ② {@code POST /api/org/{department|position}/import-{add|update}}
 *       请求 {@code {fileName,filePath}}, 返回 {@code {success,errorCount,errorExcelUrl}}。</li>
 * </ul>
 *
 * <p>为什么导出/下载用 POST: 本仓读端点必须经 ReadGate 出壳 (ReadEndpointArchTest 钉), 二进制
 * 导出与下载属动作而非行集读, 照资产台账 {@code POST /api/asset/ledger-export} 先例走 POST
 * 挂编辑点 (前端 fetch + blob 落盘); 权限策略生成器也只收 POST/PUT/DELETE/PATCH 映射。</p>
 */
public final class OrgExcelConstants {

    // ==== 文件落盘 (server/uploads/ 下本域子目录; 路径穿越防护靠形状正则 + normalize 根校验) ====
    public static final String DIR_IMPORT = "org-import";
    public static final String DIR_EXPORT = "org-export";
    public static final String EXT_XLSX = "xlsx";
    public static final String EXT_XLS = "xls";
    public static final Set<String> IMPORT_EXTS = Set.of(EXT_XLSX, EXT_XLS);

    /** 单文件上限 10MB (全局 multipart 30MB, 本域单独收紧) */
    public static final long IMPORT_MAX_BYTES = 10L * 1024 * 1024;

    /** 导入文件相对路径形状: org-import/<yyyyMM>/<12hex>_<安全原名>.<xlsx|xls> */
    public static final String IMPORT_PATH_REGEX =
            "^org-import/\\d{6}/[0-9a-f]{12}_[A-Za-z0-9_\\-\\p{IsHan}]{1,80}\\.(?:xlsx|xls)$";
    /** 导出/错误 Excel 相对路径形状: org-export/<yyyyMM>/<12hex>_<安全原名>.xlsx */
    public static final String EXPORT_PATH_REGEX =
            "^org-export/\\d{6}/[0-9a-f]{12}_[A-Za-z0-9_\\-\\p{IsHan}]{1,120}\\.xlsx$";

    /** 磁盘安全名清洗: 分隔符/控制符/空白一律下划线, 保留中文 */
    public static final String UNSAFE_CHARS_REGEX = "[\\\\/:*?\"<>|\\s\\p{Cntrl}]";
    public static final String SAFE_NAME_REPLACEMENT = "_";
    public static final String DOT = ".";
    public static final String DASH = "-";
    public static final String MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    public static final String REL_TEMPLATE = "%s/%s/%s_%s.%s";
    public static final String UNTITLED = "file";
    /** 生成文件名前缀长度 (12 位 hex + 下划线), 下载时据此取回展示名 */
    public static final int UUID_PREFIX_LEN = 13;
    public static final int UUID_LEN = 12;
    public static final int SAFE_NAME_MAX = 80;

    /** 下载地址模板 (url 由本服务拼, 前端直接打开/下载) */
    public static final String EXPORT_URL_TEMPLATE = "/api/org/export/download?path=%s";

    /** 导出文件名 (含公司名与日期中文名) */
    public static final String DEPT_EXPORT_NAME = "%s企业-部门列表导出_%s.xlsx";
    public static final String POSITION_EXPORT_NAME = "%s企业-岗位列表导出_%s.xlsx";
    public static final String ERROR_FILE_NAME = "%s-导入错误明细_%s.xlsx";
    public static final String COMPANY_FALLBACK = "公司";
    /** 公司根信息单例主键 (V134 hros_org_company, 导出文件名取公司名) */
    public static final long COMPANY_ID = 1L;

    // ==== 工作表与错误表 ====
    public static final String SHEET_DEPT = "部门列表";
    public static final String SHEET_POSITION = "岗位列表";
    public static final String SHEET_ERROR = "错误明细";
    public static final String ERROR_COL_LINE = "行号";
    public static final String ERROR_COL_REASON = "错误原因";
    public static final String[] ERROR_HEADERS = {ERROR_COL_LINE, ERROR_COL_REASON};

    // ==== 部门表头 (导出与导入共用单源) ====
    public static final String DEPT_COL_ID = "部门ID";
    public static final String DEPT_COL_NAME = "部门名称";
    public static final String DEPT_COL_CODE = "组织编码";
    public static final String DEPT_COL_TYPE = "组织类型";
    public static final String DEPT_COL_STATUS = "状态";
    public static final String DEPT_COL_OPEN_DATE = "启用日期";
    public static final String DEPT_COL_CLOSE_DATE = "停用日期";
    public static final String DEPT_COL_SHORT_NAME = "组织简称";
    public static final String DEPT_COL_ABILITY = "组织职能";
    public static final String DEPT_COL_DESCRIPTION = "组织描述";
    public static final String DEPT_COL_REMARK = "备注";
    public static final String DEPT_COL_VIRTUAL = "是否虚拟组织";
    public static final String DEPT_COL_LEADER = "负责人";
    public static final String DEPT_COL_BRANCH_LEADER = "分管领导";
    public static final String DEPT_COL_SORT = "排序";
    public static final String DEPT_COL_PARENT = "上级部门";
    public static final String DEPT_COL_FULL_PATH = "完整路径";

    public static final String[] DEPT_HEADERS = {DEPT_COL_ID, DEPT_COL_NAME, DEPT_COL_CODE,
        DEPT_COL_TYPE, DEPT_COL_STATUS, DEPT_COL_OPEN_DATE, DEPT_COL_CLOSE_DATE,
        DEPT_COL_SHORT_NAME, DEPT_COL_ABILITY, DEPT_COL_DESCRIPTION, DEPT_COL_REMARK,
        DEPT_COL_VIRTUAL, DEPT_COL_LEADER, DEPT_COL_BRANCH_LEADER,
        DEPT_COL_SORT, DEPT_COL_PARENT, DEPT_COL_FULL_PATH};

    public static final String[] DEPT_ID_ALIASES = {DEPT_COL_ID, "部门id", "ID"};
    public static final String[] DEPT_NAME_ALIASES = {DEPT_COL_NAME, "组织名称"};
    public static final String[] DEPT_CODE_ALIASES = {DEPT_COL_CODE, "编码"};
    public static final String[] DEPT_TYPE_ALIASES = {DEPT_COL_TYPE, "类型"};
    public static final String[] DEPT_SHORT_ALIASES = {DEPT_COL_SHORT_NAME, "简称"};
    public static final String[] DEPT_ABILITY_ALIASES = {DEPT_COL_ABILITY, "职能"};
    public static final String[] DEPT_DESCRIPTION_ALIASES = {DEPT_COL_DESCRIPTION, "描述"};
    public static final String[] DEPT_VIRTUAL_ALIASES = {DEPT_COL_VIRTUAL, "是否虚拟"};
    public static final String[] DEPT_PARENT_ALIASES = {DEPT_COL_PARENT, "上级组织"};
    public static final String[] DEPT_FULL_PATH_ALIASES = {DEPT_COL_FULL_PATH, "父链"};

    // ==== 岗位表头 ====
    public static final String POSITION_COL_ID = "岗位ID";
    public static final String POSITION_COL_NAME = "岗位名称";
    public static final String POSITION_COL_NUMBER = "岗位编号";
    public static final String POSITION_COL_ALIAS = "别名";
    public static final String POSITION_COL_CATEGORY = "岗位类别";
    public static final String POSITION_COL_DEPARTMENT = "所属部门";
    public static final String POSITION_COL_EDUCATION = "学历要求";
    public static final String POSITION_COL_DUTY = "岗位职责";
    public static final String POSITION_COL_REQUIREMENT = "任职要求";
    public static final String POSITION_COL_MANAGEMENT = "是否管理岗";
    public static final String POSITION_COL_KEY_ROLE = "是否关键岗";
    public static final String POSITION_COL_DEVELOPER = "是否研发岗";
    public static final String POSITION_COL_ON_DUTY = "在职人数";
    public static final String POSITION_COL_STATUS = "状态";
    public static final String POSITION_COL_OPEN_DATE = "启用日期";
    public static final String POSITION_COL_CLOSE_DATE = "停用日期";
    public static final String POSITION_COL_REMARK = "备注";

    public static final String[] POSITION_HEADERS = {POSITION_COL_ID, POSITION_COL_NAME,
        POSITION_COL_NUMBER, POSITION_COL_ALIAS, POSITION_COL_CATEGORY, POSITION_COL_DEPARTMENT,
        POSITION_COL_EDUCATION, POSITION_COL_DUTY, POSITION_COL_REQUIREMENT,
        POSITION_COL_MANAGEMENT, POSITION_COL_KEY_ROLE, POSITION_COL_DEVELOPER,
        POSITION_COL_ON_DUTY, POSITION_COL_STATUS, POSITION_COL_OPEN_DATE,
        POSITION_COL_CLOSE_DATE, POSITION_COL_REMARK};

    public static final String[] POSITION_ID_ALIASES = {POSITION_COL_ID, "岗位id", "ID"};
    public static final String[] POSITION_NAME_ALIASES = {POSITION_COL_NAME, "岗位"};
    public static final String[] POSITION_NUMBER_ALIASES = {POSITION_COL_NUMBER, "编号"};
    public static final String[] POSITION_CATEGORY_ALIASES = {POSITION_COL_CATEGORY, "类别"};
    public static final String[] POSITION_DEPARTMENT_ALIASES = {POSITION_COL_DEPARTMENT, "部门"};
    public static final String[] POSITION_DUTY_ALIASES = {POSITION_COL_DUTY, "职责"};

    // ==== 单元格值域 ====
    public static final String YES = "是";
    public static final String NO = "否";
    public static final Set<String> TRUE_TEXTS = Set.of(YES, "true", "TRUE", "1", "Y", "y");
    public static final Set<String> FALSE_TEXTS = Set.of(NO, "false", "FALSE", "0", "N", "n");
    /** 上级部门留空/填写以下标记 = 根节点 */
    public static final Set<String> ROOT_PARENT_MARKERS = Set.of("无", "-", "—", "根节点");
    public static final String YES_NO_SEPARATOR = "是/否";
    public static final String DATE_PATTERN_TEXT = "yyyy-MM-dd";

    // ==== 枚举/字典不可用时的兜底 ====
    public static final String STATUS_DEPT = "状态";
    public static final String STATUS_POSITION = "状态";

    // ==== 行级错误文案 (进错误 Excel, 均为中文一句) ====
    public static final String MSG_DEPT_ID_OR_CODE_REQUIRED = "部门ID与组织编码至少填写一个";
    public static final String MSG_POSITION_ID_OR_NUMBER_REQUIRED = "岗位ID与岗位编号至少填写一个";
    public static final String MSG_DEPT_NAME_REQUIRED = "部门名称为必填";
    public static final String MSG_DEPT_NAME_LENGTH = "部门名称须为 2~100 字";
    public static final String MSG_POSITION_NAME_REQUIRED = "岗位名称为必填";
    public static final String MSG_POSITION_NAME_TOO_LONG = "岗位名称须为 1~100 字";
    public static final String MSG_HEADER_MISSING = "缺少必填列：%s";
    public static final String MSG_DEPT_NOT_FOUND_BY_ID = "部门ID「%s」不存在";
    public static final String MSG_DEPT_NOT_FOUND_BY_CODE = "组织编码「%s」不存在";
    public static final String MSG_POSITION_NOT_FOUND_BY_ID = "岗位ID「%s」不存在";
    public static final String MSG_POSITION_NOT_FOUND_BY_NUMBER = "岗位编号「%s」不存在";
    public static final String MSG_PARENT_NOT_FOUND = "上级部门「%s」不存在或已停用";
    public static final String MSG_PARENT_AMBIGUOUS = "上级部门「%s」存在重名，请填写完整路径";
    public static final String MSG_TYPE_NOT_FOUND = "组织类型「%s」不存在";
    public static final String MSG_CATEGORY_NOT_FOUND = "岗位类别「%s」不存在";
    public static final String MSG_CATEGORY_AMBIGUOUS = "岗位类别「%s」存在重名，请填写完整路径";
    public static final String MSG_DEPARTMENT_NAME_NOT_FOUND = "所属部门「%s」不存在或已停用";
    public static final String MSG_DEPARTMENT_NAME_AMBIGUOUS = "所属部门「%s」存在重名，请填写完整路径";
    public static final String MSG_INT_INVALID = "「%s」列须为整数";
    public static final String MSG_BOOL_INVALID = "「%s」列只能填写是/否";
    public static final String MSG_DATE_INVALID = "「%s」列日期格式须为 %s";
    public static final String MSG_SYSTEM_ERROR = "处理失败：%s";
    public static final String LOG_ROW_FAILED = "组织 Excel 导入行处理失败，行号 {}";

    /** 行级错误列表拼接符 (错误文案里的多 id/多名称一句列出) */
    public static final String ID_LIST_SEPARATOR = "、";
    /** 写库时单行独立事务 (一行失败只记该行错误, 不影响其他行) */
    public static final String ERROR_ROW_PREFIX = "第 %d 行：%s";

    /** 名称长度带 (与 save 端点 @Size 同口径, 导入侧直调服务不过 bean validation) */
    public static final int POSITION_NAME_MIN_LEN = 1;
    public static final int POSITION_NAME_MAX_LEN = 100;

    private OrgExcelConstants() {
    }
}
