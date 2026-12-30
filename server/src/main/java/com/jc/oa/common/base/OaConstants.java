package com.jc.oa.common.base;

/**
 * 基础设施域共享常量 (审计列字段名 / 无会话操作人兜底名), 收编自散落字面量。
 */
public final class OaConstants {

    /** 空串全局唯一字面量 */
    public static final String EMPTY = "";
    /** 空档渲染词 (读侧缺省占位, 全仓共用) */
    public static final String DASH = "—";

    /** sys_user 演示账号 remark 前缀 (V105 起全部演示种子统一携带的稳定判据)。
     *  目录 / 审批人候选等面向用户的选人池据此排除演示行 (system 域 DirectoryQuery 与
     *  hros.approval 域 ApprovalUserRefMapper 两域消费, 故单源落 common); 库内演示种子本身保留。 */
    public static final String DEMO_REMARK_PREFIX = "演示: ";


    /** MyBatis-Plus 自动填充的审计列字段名 (实体属性名, 与 V1 schema created_at 等列对应) */
    public static final String CREATED_AT = "createdAt";
    public static final String UPDATED_AT = "updatedAt";
    public static final String CREATED_BY = "createdBy";
    public static final String UPDATED_BY = "updatedBy";

    /** 无会话时的操作人显示名兜底 (留痕/建档人列 NOT NULL 兜底; OaConstants.SYSTEM_NAME 单源) */
    public static final String SYSTEM_NAME = "系统";

    /** MyBatis-Plus .last 拼接的行数尾巴 (业务代码拼接 SQL 照硬规定收编; mapper 注解内完整 SQL 走注解值豁免) */
    public static final String SQL_LIMIT = "limit ";
    public static final String SQL_LIMIT_ONE = "limit 1";
    /** 行锁尾巴 (token 一次性提交与其它需串行的单行读) */
    public static final String SQL_FOR_UPDATE = "for update";

    /** uk 约束名提取正则 (DupKeyGuard 报文退化扫描; PG 真栈走 ServerErrorMessage, 单测裸 message 走这里) */
    public static final String RE_UK_CONSTRAINT = "constraint \"([a-z0-9_]+)\"";

    /** JSONB 序列化/反序列化失败文案 (OaJsonb 单源; 收编前为 flow/settle 域各持一份) */
    public static final String JSON_SERIALIZE_FAIL = "JSONB 序列化失败";
    public static final String JSON_DESER_FAIL = "JSONB 反序列化失败";

    /** 业务时区 id (OaTime.ZONE 单源; timestamptz 读写与 ISO-UTC 换算同挂) */
    public static final String ZONE_BUSINESS = "Asia/Shanghai";

    /** 全局时间格式 (OaTime 单源; JacksonConfig 序列化同口径) */
    public static final String PATTERN_DATE_TIME = "yyyy-MM-dd HH:mm:ss";
    public static final String PATTERN_MINUTE = "yyyy-MM-dd HH:mm";
    public static final String PATTERN_DATE = "yyyy-MM-dd";
    public static final String PATTERN_MONTH = "yyyy-MM";
    public static final String PATTERN_YYYYMM = "yyyyMM";
    public static final String PATTERN_YYMM = "yyMM";
    /** 资产编号日期段 (ZGS-BJBDN-yymmdd-0001-LSY, AS3) */
    public static final String PATTERN_YYMMDD = "yyMMdd";
    /** 需求单号日期段 (XQ-yyyyMMdd-NNN; 需求管理刀 2026-11-19) */
    public static final String PATTERN_YYYYMMDD = "yyyyMMdd";
    public static final String PATTERN_ISO = "yyyy-MM-dd'T'HH:mm:ss";
    public static final String PATTERN_ISO_MILLI = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'";

    // ---- 通用图像 (common/util/ImageJpegUtils 单源; 打卡比对/缩略图与 OCR 压图共用) ----
    /** 重编格式 (ImageIO writer 名; 与文件扩展名 "jpg" 不同语义) */
    public static final String IMAGE_FORMAT_JPEG = "JPEG";
    /** JPEG 压缩质量百分数 (85 = 0.85; 浮点只在 ImageJpegUtils 方法体内由本值折出) */
    public static final int JPEG_QUALITY_PERCENT = 85;

    // ---- 分页 (common/web/PageSupport 单源; 收编 11 处域 Constants 重复定义, 原 int/long 两派统一 long) ----
    /** 每页大小上限 (超限夹取, 安全语义) */
    public static final long PAGE_MAX_SIZE = 200;

    // ---- 留痕 (common/audit/LogAction 单源; 收编六域枚举同形防御分支文案) ----
    /** LogAction.format 无文案模板的兜底文案 (%s = 枚举名) */
    public static final String LOG_ACTION_NO_TEXT = "%s 无文案模板, detail 走 addRaw";

    // ---- CSV 词表 (common/sheet/CsvUtils 单源; 解析端/渲染端共用 RFC 4180 词) ----
    /** UTF-8 BOM (Excel 双击直开不乱码; 渲染端加头, 解析端去头) */
    public static final String CSV_BOM = "\uFEFF";
    /** 字段分隔符 (逗号) */
    public static final String CSV_SEP = ",";
    /** 引号与翻倍引号 (RFC 4180: 含分隔符/引号/换行的字段包引号, 内部引号翻倍) */
    public static final String CSV_QUOTE = "\"";
    public static final String CSV_QUOTE_PAIR = "\"\"";
    /** 行尾词 (渲染端恒出 \n; 解析端把 \r\n 与 \r 归一成 \n) */
    public static final String CSV_NEWLINE = "\n";
    /** Windows 回车换行对 (解析端归一前的输入形态) */
    public static final String CSV_CRLF = "\r\n";

    private OaConstants() {
    }
}
