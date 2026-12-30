package com.jc.oa.ocr;

import com.jc.oa.common.web.ErrorCode;

/**
 * 图片识别提取域错误码 (OCR-xxxx)。
 * 业务失败一律 HTTP 200 + envelope code, 不用 4xx 表达。
 */
public enum OcrErrorCode implements ErrorCode {

    /** OCR-0001 识别功能未配置 (OA_GLM_API_KEY 未配) */
    DISABLED("OCR-0001", "识别功能未配置，请联系管理员"),

    /** OCR-0002 未知单据类型 ({} = 请求里的 type 回显) */
    TYPE_UNKNOWN("OCR-0002", "不认识的识别类型「{}」"),

    /** OCR-0003 识别服务调用失败 (网络/上游报错/回包解析失败, 统一口径不外泄细节) */
    UPSTREAM("OCR-0003", "识别服务暂时不可用，请稍后再试或手填"),

    /** OCR-0004 附件缺失或不是图片 (第一版只收 jpg/jpeg/png; resolve 缺文件折 FILE-0001 在先) */
    FILE_NOT_IMAGE("OCR-0004", "识别只支持图片（jpg / jpeg / png），PDF 请先转成图片再识别");

    private final String code;
    private final String message;

    OcrErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
