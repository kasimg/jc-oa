package com.jc.oa.hros.org.util;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.common.file.FileConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.OrgExcelConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import com.jc.oa.common.file.RelPathGuard;
import com.jc.oa.common.file.DownloadSupport;

/**
 * 组织域 Excel 文件落盘 (独立于公共附件域, 不扩 FileConstants.BIZ —— 避免跨域权限耦合):
 * 导入落 {@code <oa.upload-dir>/org-import/<yyyyMM>/}, 导出与错误 Excel 落
 * {@code <oa.upload-dir>/org-export/<yyyyMM>/}; 文件名服务端生成 (12hex 前缀 + 清洗原名), 防路径穿越。
 *
 * <p>读侧只认两条形状正则 (结构上排除 {@code ..} 与分隔符逃逸), 再 normalize 二次确认仍在根目录内
 * —— 三步走 {@link RelPathGuard} 单源, 响应段走 {@link DownloadSupport} 单源。
 * 导入文件两步协议: 第一步 storeImport 返回相对路径, 第二步按相对路径 readImport; 导出下载走 download。</p>
 */
@Slf4j
@Component
public class OrgExcelFileStore {

    /** 导入路径形状 (org-import/<yyyyMM>/<12hex>_<安全原名>.<xlsx|xls>) */
    private static final Pattern IMPORT_PATH = Pattern.compile(OrgExcelConstants.IMPORT_PATH_REGEX);
    /** 导出/错误 Excel 路径形状 (org-export/<yyyyMM>/<12hex>_<安全原名>.xlsx) */
    private static final Pattern EXPORT_PATH = Pattern.compile(OrgExcelConstants.EXPORT_PATH_REGEX);

    private final Path root;

    public OrgExcelFileStore(OaProps props) {
        this.root = Paths.get(props.uploadDir()).toAbsolutePath().normalize();
    }

    /** 第一步上传: 扩展名白名单 + 10MB 上限, 返回原名/相对路径/字节数 */
    public StoredImport storeImport(MultipartFile file) {
        if (file == null || file.getSize() == 0) {
            throw OrgErrorCode.IMPORT_FILE_EMPTY.of();
        }
        if (file.getSize() > OrgExcelConstants.IMPORT_MAX_BYTES) {
            throw OrgErrorCode.IMPORT_FILE_TOO_LARGE.of();
        }
        String original = baseName(file.getOriginalFilename());
        String ext = cleanExt(original);
        if (!OrgExcelConstants.IMPORT_EXTS.contains(ext)) {
            throw OrgErrorCode.IMPORT_FILE_TYPE_INVALID.of();
        }
        String safeName = safeNameWithoutExt(original);
        String rel = relPath(OrgExcelConstants.DIR_IMPORT, safeName, ext);
        Path target = root.resolve(rel).normalize();
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, file.getBytes());
        } catch (IOException e) {
            throw OrgErrorCode.IMPORT_FILE_MISSING.of();
        }
        return new StoredImport(original, rel, file.getSize());
    }

    /** 导出/错误 Excel 落盘, 返回相对路径; 调用方把它转成下发给前端的 url */
    public String storeExport(String displayName, byte[] bytes) {
        String ext = OrgExcelConstants.EXT_XLSX;
        String safeName = safeNameWithoutExt(displayName);
        String rel = relPath(OrgExcelConstants.DIR_EXPORT, safeName, ext);
        Path target = root.resolve(rel).normalize();
        if (!target.startsWith(root)) {
            throw OrgErrorCode.EXCEL_EXPORT_FAILED.of();
        }
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
        } catch (IOException e) {
            throw OrgErrorCode.EXCEL_EXPORT_FAILED.of();
        }
        return rel;
    }

    /** 第二步导入: 形状不符/越根/文件不存在一律 ORG-1094 (不把 NoSuchFile 漏成 500) */
    public byte[] readImport(String relPath) {
        Path target = RelPathGuard.requireFile(
                RelPathGuard.resolveIn(root, IMPORT_PATH, relPath, OrgErrorCode.IMPORT_FILE_MISSING),
                OrgErrorCode.IMPORT_FILE_MISSING);
        try {
            return Files.readAllBytes(target);
        } catch (IOException e) {
            throw OrgErrorCode.IMPORT_FILE_MISSING.of();
        }
    }

    /** 导出下载: 只认 org-export 形状, 二进制直出不走 envelope; 缺文件折 ORG-1094 */
    public ResponseEntity<Resource> download(String relPath) {
        Path target = RelPathGuard.requireFile(
                RelPathGuard.resolveIn(root, EXPORT_PATH, relPath, OrgErrorCode.IMPORT_FILE_MISSING),
                OrgErrorCode.IMPORT_FILE_MISSING);
        long size;
        try {
            size = Files.size(target);
        } catch (IOException e) {
            throw OrgErrorCode.IMPORT_FILE_MISSING.of();
        }
        String diskName = target.getFileName().toString();
        String displayName = diskName.length() > OrgExcelConstants.UUID_PREFIX_LEN
                ? diskName.substring(OrgExcelConstants.UUID_PREFIX_LEN) : diskName;
        return DownloadSupport.attachment(target, size, displayName,
                MediaType.parseMediaType(OrgExcelConstants.MIME_XLSX));
    }

    /** 相对路径 = <目录>/<yyyyMM>/<12hex>_<安全名>.<ext> */
    private static String relPath(String dir, String safeName, String ext) {
        String uuid = UUID.randomUUID().toString().replace(OrgExcelConstants.DASH, OaConstants.EMPTY);
        String shortUuid = uuid.substring(0, OrgExcelConstants.UUID_LEN);
        return String.format(OrgExcelConstants.REL_TEMPLATE, dir,
                OaTime.today().format(OaTime.YYYYMM), shortUuid, safeName, ext);
    }

    /** 浏览器可能连路径一起给 (IE/部分表单), 只取末段 */
    private static String baseName(String raw) {
        if (!OaTexts.hasText(raw)) {
            return OrgExcelConstants.UNTITLED;
        }
        String slashed = raw.replace('\\', '/');
        return OaTexts.trim(slashed.substring(slashed.lastIndexOf(FileConstants.SEP_PATH) + 1));
    }

    /** 清洗后的裸扩展名 (小写字母数字, 无扩展名 = 空串) */
    private static String cleanExt(String original) {
        int dot = original.lastIndexOf(OrgExcelConstants.DOT);
        if (dot < 0 || dot == original.length() - 1) {
            return OaConstants.EMPTY;
        }
        return original.substring(dot + 1).toLowerCase();
    }

    /** 去掉扩展名后的安全文件名 (危险字符/空白 → 下划线, 保留中文; 截断到 80 字) */
    private static String safeNameWithoutExt(String original) {
        int dot = original.lastIndexOf(OrgExcelConstants.DOT);
        String head = dot > 0 ? original.substring(0, dot) : original;
        String cleaned = OaTexts.trim(head.replaceAll(OrgExcelConstants.UNSAFE_CHARS_REGEX,
                OrgExcelConstants.SAFE_NAME_REPLACEMENT));
        if (!OaTexts.hasText(cleaned)) {
            return OrgExcelConstants.UNTITLED;
        }
        return cleaned.length() <= OrgExcelConstants.SAFE_NAME_MAX
                ? cleaned : cleaned.substring(0, OrgExcelConstants.SAFE_NAME_MAX);
    }

    /** 第一步上传结果 (path = 相对路径, name = 用户视角原名) */
    public record StoredImport(String name, String path, long size) {
    }
}
