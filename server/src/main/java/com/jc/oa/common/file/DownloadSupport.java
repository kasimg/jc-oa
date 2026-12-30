package com.jc.oa.common.file;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.PathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * 下载响应组装单源 (收编 FileStore 与各导出 FileStore/控制器各自复制的 ContentDisposition +
 * ResponseEntity 段): 二进制直出不走 ApiResult envelope; 文件名统一 {@code filename*(UTF-8)}
 * RFC 5987 编码 (attendance 原先手工 URL 编码的展示名随此归一); attachment/inline 型别在
 * 方法名上显式 (FileStore download/preview 双头显先例); 媒体类型由调用方声明
 * (xlsx 固定类型 / 通用二进制 / MediaTypeFactory 推断)。
 *
 * <p>Path 形 target 应已经 {@link RelPathGuard} 校验; 缺文件在 guard 的 requireFile 步折错误码。</p>
 */
public final class DownloadSupport {

    private DownloadSupport() {
    }

    /** 附件下载 (磁盘文件体): target 应已经 RelPathGuard 校验 */
    public static ResponseEntity<Resource> attachment(Path target, long size, String displayName,
            MediaType mediaType) {
        return respond(new PathResource(target), size, displayName, mediaType,
                ContentDisposition.attachment());
    }

    /** 内嵌预览 (inline): 与 attachment 同闸同解析, 差异仅 disposition (KB5 双头显) */
    public static ResponseEntity<Resource> inline(Path target, long size, String displayName,
            MediaType mediaType) {
        return respond(new PathResource(target), size, displayName, mediaType,
                ContentDisposition.inline());
    }

    /** 附件下载 (内存字节体): 台账/报表导出等 service 现算产物, 不落盘直出 */
    public static ResponseEntity<Resource> attachment(byte[] bytes, String displayName,
            MediaType mediaType) {
        return respond(new ByteArrayResource(bytes), bytes.length, displayName, mediaType,
                ContentDisposition.attachment());
    }

    /** 流式附件下载 (zip 现算等边算边发体, 2026-12-16 公司资料打包): 头与 attachment 同源,
     *  长度未知不设 contentLength; 体由调用方写入响应流 (内存 O(1), 大包不落堆) */
    public static ResponseEntity<StreamingResponseBody> attachmentStream(String displayName,
            MediaType mediaType, StreamingResponseBody body) {
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(displayName, StandardCharsets.UTF_8).build().toString())
                .body(body);
    }

    /** 共用组装 (型别差异只在 disposition builder; ContentDisposition/URLDecoder 全仓只许本包使用) */
    private static ResponseEntity<Resource> respond(Resource body, long size, String displayName,
            MediaType mediaType, ContentDisposition.Builder disposition) {
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(size)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition
                        .filename(displayName, StandardCharsets.UTF_8).build().toString())
                .body(body);
    }
}
