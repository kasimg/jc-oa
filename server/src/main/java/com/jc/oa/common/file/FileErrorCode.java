package com.jc.oa.common.file;

import com.jc.oa.common.web.ErrorCode;

/**
 * 文件域错误码 (FILE-0001~0003) — 附件落盘与下载 (E5)。
 * 业务失败一律 HTTP 200 + envelope code, 与其余域一致; 下载成功路径才返二进制。
 */
public enum FileErrorCode implements ErrorCode {

    /** FILE-0001 文件不存在或已丢失 (相对路径形状不合法 / 磁盘无此文件) */
    LOST("FILE-0001", "文件不存在或已丢失"),

    /** FILE-0002 上传文件为空 */
    EMPTY("FILE-0002", "请选择要上传的文件"),

    /** FILE-0003 上传文件超过大小上限 (spring.servlet.multipart.max-file-size) */
    TOO_LARGE("FILE-0003", "文件超过大小上限"),

    /** FILE-0004 落盘失败 (写 IO 异常; 读不到走 LOST) */
    WRITE_FAILED("FILE-0004", "文件写入失败, 请重试"),

    /** FILE-0005 归属域不认识 (biz domain 白名单外) */
    DOMAIN_BAD("FILE-0005", "不支持的文件归属域"),

    /** FILE-0006 类型不在该域白名单 (乙4: biz=supplier 只收 pdf/jpg/jpeg/png, 其余五域不设限) */
    TYPE_NOT_ALLOWED("FILE-0006", "不支持的文件类型, 只收 pdf / jpg / png"),

    /** FILE-0007 人事材料附件类型不在白名单 (V142: 证件照/学历/离职证明等) */
    PERSONNEL_TYPE_NOT_ALLOWED("FILE-0007", "不支持的文件类型, 只收图片 / pdf / office 文档");

    private final String code;
    private final String message;

    FileErrorCode(String code, String message) {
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
