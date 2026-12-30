package com.jc.oa.common.file;

import java.util.Locale;
import java.util.Set;

/**
 * 统一预览格式判定单源 (任务计划 2026-12-22 §3.3): 展示名末段扩展名 → 原生内嵌 / Office 可转 /
 * 不支持。原生 = pdf + 六种图片 (inline 原字节); Office 六格式走 LibreOffice 懒转 PDF;
 * 其余一律回退 attachment 原字节。前端 web/src/biz/preview.ts 同口径另持一份。
 */
public final class PreviewFormat {

    /** 原生内嵌 (inline 原字节, 按扩展名推断 MediaType) */
    private static final Set<String> NATIVE = Set.of("pdf", "jpg", "jpeg", "png", "gif", "webp", "bmp");

    /** Office 六格式 (懒转 PDF 缓存, 失败/超时/缺 soffice 回退 attachment) */
    private static final Set<String> OFFICE = Set.of("doc", "docx", "xls", "xlsx", "ppt", "pptx");

    /** 格式档: NATIVE = inline 原字节; OFFICE = 转 PDF; UNSUPPORTED = attachment 原字节 */
    public enum Kind {
        NATIVE, OFFICE, UNSUPPORTED
    }

    private PreviewFormat() {
    }

    /** 展示名 → 格式档; 无扩展名/扩展名空 → UNSUPPORTED */
    public static Kind of(String name) {
        String ext = extOf(name);
        if (NATIVE.contains(ext)) {
            return Kind.NATIVE;
        }
        return OFFICE.contains(ext) ? Kind.OFFICE : Kind.UNSUPPORTED;
    }

    /** 展示名末段扩展名 (小写); 无点或点在末尾 = 空串 */
    private static String extOf(String name) {
        if (name == null) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        return dot < 0 || dot == name.length() - 1 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
