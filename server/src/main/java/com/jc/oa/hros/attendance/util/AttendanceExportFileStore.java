package com.jc.oa.hros.attendance.util;

import com.jc.oa.common.config.OaProps;
import com.jc.oa.common.file.DownloadSupport;
import com.jc.oa.common.file.RelPathGuard;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.AttendanceExportTexts;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import com.jc.oa.hros.attendance.AttendanceExportTexts;
import com.jc.oa.common.base.OaTime;

/**
 * 考勤导出文件落盘 (V149, 仿 PersonnelExcelFileStore 形态独立落域目录):
 * CSV 落 <oa.upload-dir>/attendance-export/<yyyyMM>/, 文件名服务端生成,
 * 下载走 {@link RelPathGuard}/{@link DownloadSupport} 单源 (URL 解码契约为显式 decode 形)。
 */
@Component
public class AttendanceExportFileStore {

    /** 导出 CSV 路径形状 (attendance-export/<yyyyMM>/<12hex>_<安全原名>.csv) */
    private static final Pattern EXPORT_PATH =
            Pattern.compile(AttendanceExportTexts.EXPORT_PATH_REGEX);

    private final Path root;

    public AttendanceExportFileStore(OaProps props) {
        this.root = Paths.get(props.uploadDir()).toAbsolutePath().normalize();
    }

    /** xlsx 落盘 (V199 E4 月报两页工作簿), 返回 URL 编码相对路径 (调用方转 url); 路径穿越拒 ATT-1080 */
    public String storeXlsx(String displayName, byte[] content) throws Exception {
        String rel = String.format(AttendanceArchiveConstants.XLSX_REL_TEMPLATE,
                OaTime.now().format(OaTime.YYYYMM), shortUuid(), safeFileName(displayName));
        return storeXlsxAt(rel, content);
    }

    /** 基地考勤 xlsx 落盘: 路径强制绑定 base-<baseId>/ 命名空间, 物理隔离总部与他基地文件 */
    public String storeBaseXlsx(long baseId, String displayName, byte[] content) throws Exception {
        String rel = String.format(AttendanceArchiveConstants.XLSX_BASE_REL_TEMPLATE,
                baseId, OaTime.now().format(OaTime.YYYYMM), shortUuid(), safeFileName(displayName));
        return storeXlsxAt(rel, content);
    }

    /** 受控下载 (URL 解码 + 形状正则 + 根校验 + 文件存在, 全走 RelPathGuard 单源) */
    public ResponseEntity<Resource> download(String rel) throws Exception {
        return downloadWithPattern(EXPORT_PATH, rel);
    }

    /** 基地考勤导出受控下载: 除根校验外严格锁定 attendance-export/base-<baseId>/ 前缀 */
    public ResponseEntity<Resource> downloadForBase(long baseId, String rel) throws Exception {
        Pattern basePattern = Pattern.compile(String.format(AttendanceExportTexts.BASE_EXPORT_PATH_REGEX, baseId));
        return downloadWithPattern(basePattern, rel);
    }

    private String storeXlsxAt(String rel, byte[] content) throws Exception {
        Path target = root.resolve(rel).normalize();
        if (!target.startsWith(root)) {
            throw AttendanceErrorCode.EXPORT_PATH_TRAVERSAL.of();
        }
        Files.createDirectories(target.getParent());
        Files.write(target, content);
        return URLEncoder.encode(rel, StandardCharsets.UTF_8);
    }

    private ResponseEntity<Resource> downloadWithPattern(Pattern shape, String rel) throws Exception {
        Path target = RelPathGuard.requireFile(
                RelPathGuard.resolveInDecoded(root, shape, rel,
                        AttendanceErrorCode.EXPORT_PATH_INVALID),
                AttendanceErrorCode.EXPORT_PATH_INVALID);
        long size;
        try {
            size = Files.size(target);
        } catch (IOException e) {
            throw AttendanceErrorCode.EXPORT_PATH_INVALID.of();
        }
        return DownloadSupport.attachment(target, size, target.getFileName().toString(),
                MediaType.APPLICATION_OCTET_STREAM);
    }

    private static String safeFileName(String displayName) {
        return displayName.replaceAll(
                AttendanceExportTexts.SAFE_NAME_REGEX,
                AttendanceExportTexts.SAFE_NAME_REPLACE);
    }

    private static String shortUuid() {
        return UUID.randomUUID().toString()
                .replace(AttendanceExportTexts.DASH, AttendanceExportTexts.CSV_EMPTY)
                .substring(0, 12);
    }
}
