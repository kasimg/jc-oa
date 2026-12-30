package com.jc.oa.hros.personnel.util;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import com.jc.oa.common.file.RelPathGuard;
import com.jc.oa.common.file.DownloadSupport;

/**
 * 人事 Excel 文件落盘 (独立于公共附件域, 不扩 FileConstants.BIZ —— 避免跨域权限耦合):
 * 导出与错误 Excel 落 {@code <oa.upload-dir>/personnel-export/<yyyyMM>/};
 * 文件名服务端生成 (12hex 前缀 + 清洗原名), 下载走 {@link RelPathGuard}/{@link DownloadSupport} 单源。
 * 导入为一步 multipart (内存读, 不落盘), 故无 import 目录。
 */
@Component
public class PersonnelExcelFileStore {

    /** 导出/错误 Excel 路径形状 (personnel-export/<yyyyMM>/<12hex>_<安全原名>.xlsx) */
    private static final Pattern EXPORT_PATH =
            Pattern.compile(PersonnelFieldConstants.EXPORT_PATH_REGEX);
    private static final int UUID_LEN = 12;
    private static final int UUID_PREFIX_LEN = 13;
    private static final int SAFE_NAME_MAX = 120;

    private final Path root;

    public PersonnelExcelFileStore(OaProps props) {
        this.root = Paths.get(props.uploadDir()).toAbsolutePath().normalize();
    }

    /** 导出/错误 Excel 落盘, 返回相对路径; 调用方把它转成下发给前端的 url */
    public String storeExport(String displayName, byte[] bytes) {
        String safeName = safeNameWithoutExt(displayName);
        String uuid = UUID.randomUUID().toString().replace(PersonnelFieldConstants.FILE_UUID_DASH, OaConstants.EMPTY);
        String rel = String.format(PersonnelFieldConstants.FILE_NAME_REL_TEMPLATE, PersonnelFieldConstants.DIR_EXPORT,
                OaTime.today().format(OaTime.YYYYMM), uuid.substring(0, UUID_LEN), safeName,
                PersonnelFieldConstants.EXT_XLSX);
        Path target = root.resolve(rel).normalize();
        if (!target.startsWith(root)) {
            throw PersonnelErrorCode.EXPORT_FAILED.of();
        }
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
        } catch (IOException e) {
            throw PersonnelErrorCode.EXPORT_FAILED.of();
        }
        return rel;
    }

    /** 导出下载: 只认 personnel-export 形状, 二进制直出不走 envelope; 缺文件折 PER-1077 */
    public ResponseEntity<Resource> download(String relPath) {
        Path target = RelPathGuard.requireFile(
                RelPathGuard.resolveIn(root, EXPORT_PATH, relPath, PersonnelErrorCode.FILE_PATH_INVALID),
                PersonnelErrorCode.FILE_PATH_INVALID);
        long size;
        try {
            size = Files.size(target);
        } catch (IOException e) {
            throw PersonnelErrorCode.FILE_PATH_INVALID.of();
        }
        String diskName = target.getFileName().toString();
        String displayName = diskName.length() > UUID_PREFIX_LEN
                ? diskName.substring(UUID_PREFIX_LEN) : diskName;
        return DownloadSupport.attachment(target, size, displayName,
                MediaType.parseMediaType(PersonnelFieldConstants.MIME_XLSX));
    }

    /** 去掉扩展名后的安全文件名 (危险字符/空白 → 下划线, 保留中文; 截断到 120 字) */
    private static String safeNameWithoutExt(String original) {
        String head = OaTexts.text(original);
        int dot = head.lastIndexOf(PersonnelFieldConstants.EXT_SEPARATOR);
        if (dot > 0) {
            head = head.substring(0, dot);
        }
        String cleaned = OaTexts.trim(head.replaceAll(PersonnelFieldConstants.FILE_NAME_UNSAFE_REGEX,
                PersonnelFieldConstants.FILE_NAME_REPLACEMENT));
        if (!OaTexts.hasText(cleaned)) {
            return PersonnelFieldConstants.EXPORT_UNTITLED;
        }
        return cleaned.length() <= SAFE_NAME_MAX ? cleaned : cleaned.substring(0, SAFE_NAME_MAX);
    }
}
