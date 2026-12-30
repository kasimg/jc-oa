package com.jc.oa.common.file;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

/**
 * 统一预览编排 (任务计划 2026-12-22 §3.4): {@code /api/file/preview} 的响应分流唯一出口 ——
 * 先按 {@link FileStore#resolve} 解析 (形状/缺件 FILE-0001 与 download 同源), 再按
 * {@link PreviewFormat} 三档: 原生 (pdf/图片) inline 原字节; Office 走
 * {@link OfficePreviewSupport} 缓存或现转 PDF (成功 inline application/pdf); 不支持格式与
 * Office 任何失败路径一律回退 attachment 原字节 (不抛 500)。
 *
 * <p>归属闸/未登录仍在 {@link FileController#preview} (与 download 同闸), 本类只管响应体分流。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FilePreviewService {

    private final FileStore store;
    private final OfficePreviewSupport officePreview;

    /** 预览响应: 原生 inline / Office 转 PDF inline / 不支持与降级 attachment 原字节 */
    public ResponseEntity<Resource> preview(String relPath) {
        FileStore.StoredFile file = store.resolve(relPath);
        MediaType sourceType = FileStore.mediaOf(file.name());
        return switch (PreviewFormat.of(file.name())) {
            case NATIVE -> DownloadSupport.inline(file.path(), file.size(), file.name(), sourceType);
            case OFFICE -> officeOrFallback(relPath, file, sourceType);
            case UNSUPPORTED -> DownloadSupport.attachment(file.path(), file.size(), file.name(), sourceType);
        };
    }

    /** Office: 转出 (或命中) 缓存 PDF → inline application/pdf; 缺席 → attachment 原字节 */
    private ResponseEntity<Resource> officeOrFallback(String relPath, FileStore.StoredFile file,
            MediaType sourceType) {
        Optional<Path> pdf = officePreview.pdfFor(relPath, file.path());
        if (pdf.isPresent()) {
            try {
                return DownloadSupport.inline(pdf.get(), Files.size(pdf.get()), file.name(),
                        MediaType.APPLICATION_PDF);
            } catch (IOException e) {
                log.warn("预览缓存 PDF 取尺寸失败, 回退下载: {}", relPath, e);
            }
        }
        return DownloadSupport.attachment(file.path(), file.size(), file.name(), sourceType);
    }
}
