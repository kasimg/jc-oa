package com.jc.oa.ocr;

import java.util.Set;

/**
 * 图片识别提取基建共享常量: GLM 报文键 / 清洗正则与脏格式词 / 识别附件口径 / 技术告警文案。
 * 业务词 (单据类型值域、识图提示词、字段键) 随单据定义住归属域 (供应商材料 = supplier 域
 * SupplierOcrConstants, 2026-11-07 域边界从严刀期3包H 迁出) —— ocr 不认业务词;
 * 加单据类型 = 归属域加 {@code *Parser} 实现类, 注册表与编排零改动。
 */
public final class OcrConstants {

    // ---- GLM chat/completions 报文键 ----
    public static final String KEY_MODEL = "model";
    public static final String KEY_MESSAGES = "messages";
    public static final String KEY_ROLE = "role";
    public static final String ROLE_USER = "user";
    public static final String KEY_CONTENT = "content";
    public static final String KEY_TYPE = "type";
    public static final String TYPE_IMAGE_URL = "image_url";
    public static final String TYPE_TEXT = "text";
    public static final String KEY_IMAGE_URL = "image_url";
    public static final String KEY_URL = "url";
    public static final String KEY_TEXT = "text";
    public static final String NODE_CHOICES = "choices";
    public static final String NODE_MESSAGE = "message";
    public static final String NODE_CONTENT = "content";
    public static final String HEADER_AUTHORIZATION = "Authorization";
    public static final String BEARER_PREFIX = "Bearer ";
    /** 图片内联形态 (data URL; 统一转 JPEG 后内联) */
    public static final String DATA_URL_PREFIX = "data:image/jpeg;base64,";

    // ---- 回包清洗 (模型偶尔裹 markdown 围栏, 抠首尾大括号兜住) ----
    public static final String BRACE_OPEN = "{";
    public static final String BRACE_CLOSE = "}";

    // ---- 图片压缩 (发送前; 纯 JDK 单源 common/util/ImageJpegUtils; 长边上限已迁 OcrProps oa.ocr.send-max-px) ----

    // ---- 识别附件口径: 只认调用方钉死的关联域 + 图片扩展 (第一版不收 PDF, 提示转图) ----
    public static final String SEP_PATH = "/";
    public static final String SEP_DOT = ".";
    public static final String EXT_JPG = "jpg";
    public static final String EXT_JPEG = "jpeg";
    public static final String EXT_PNG = "png";
    public static final Set<String> IMAGE_EXTS = Set.of(EXT_JPG, EXT_JPEG, EXT_PNG);

    // ---- 脏格式清洗 (照 SupplierConstants.RE_* 收编惯例; 正则词表单源在此) ----
    public static final String RE_NON_NUMERIC = "[^0-9.]";
    /** 日期抠取: 「2020年1月6日 / 2020.01.06 / 2020-01-06」→ 三段数字; 分隔符含 - 放类尾防义歧 */
    public static final String RE_DATE_PARTS = "(\\d{4})[年./\\-](\\d{1,2})[月./\\-](\\d{1,2})日?";
    public static final String RE_SPACE = "\\s";
    /** 「长期」= 无截止日, 清洗为空 (missing), 不硬造日期 */
    public static final String TEXT_LONG_TERM = "长期";
    public static final String FMT_ISO_DATE = "%04d-%02d-%02d";

    // ---- 技术告警文案 (log.warn 占位 {} 走 SLF4J 原生) ----
    public static final String LOG_UPSTREAM_FAILED = "[ocr] GLM 调用失败: {}";
    public static final String LOG_PARSE_FAILED = "[ocr] GLM 回包解析失败: {}";

    // ---- 外呼超时已迁 OcrProps (oa.ocr.connect/read-timeout-ms) ----

    private OcrConstants() {
    }
}
