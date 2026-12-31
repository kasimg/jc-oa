package com.jc.oa.common.file;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTime;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.common.security.ActorUtils;
import java.util.Set;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import com.jc.oa.common.file.FileConstants;
import lombok.extern.slf4j.Slf4j;
import com.jc.oa.common.base.OaTexts;

/**
 * 附件本地磁盘存储 (E5) — 落盘 + 相对路径入库, 根目录 {@code oa.upload-dir} (缺省 ./uploads)。
 *
 * <p>路径形状 {@code <biz>/<yyyyMM>/<12位hex>_<安全化原名>.<ext>} 由本类唯一生成。
 * JSONB 载体（settle 材料 / reim 发票 / ar 客户结算单 / contract 附件 / flow 审批件）只把这个
 * 相对路径当字符串存进既有列，零 DDL；关系表载体 {@code sup_file} 走 V34 的
 * {@code path VARCHAR(300)} 列，NULL = 历史行只有元数据、盘上无实体件。
 *
 * <p>安全边界全在 {@link RelPathGuard}（读侧三步单源）：入库路径可能被改写，读侧一律按
 * {@link #REL_PATH} 逐字符复核（该形状结构上不含 {@code ..} 与任何分隔符逃逸），再 normalize
 * 后二次确认仍在根目录内。
 */
@Slf4j
@Component
public class FileStore {


    /** 合法相对路径: 恰好 store 会产出的形状, 结构上排除遍历与越权拼接 */
    private static final Pattern REL_PATH =
            Pattern.compile(FileConstants.RE_STORED_PATH);

    /** 浏览器原名里的非法/危险字符 → 下划线 (Windows 保留字符一并挡, 便于日后换 NAS/对象存储) */
    private static final Pattern UNSAFE = Pattern.compile(FileConstants.RE_UNSAFE);

    /** 扩展名只留字母数字, 最长 8 */
    private static final Pattern EXT = Pattern.compile(FileConstants.RE_EXT);


    private final Path root;
    private final FileProps fileProps;
    private final Set<String> extraAllowedExts;
    private final FileUploadOwnerWriter ownerWriter;

    public FileStore(OaProps props, FileProps fileProps, FileUploadOwnerWriter ownerWriter) {
        this.root = Paths.get(props.uploadDir()).toAbsolutePath().normalize();
        this.fileProps = fileProps;
        this.extraAllowedExts = fileProps.normalizedExtraAllowedExts();
        this.ownerWriter = ownerWriter;
    }

    /** 落盘一条附件, 返回入库相对路径与展示名 */
    public Stored store(String biz, MultipartFile file) {
        if (biz == null || !FileConstants.BIZ.contains(biz)) {
            throw FileErrorCode.DOMAIN_BAD.of();
        }
        if (file == null || file.isEmpty()) {
            throw FileErrorCode.EMPTY.of();
        }
        String original = baseName(file.getOriginalFilename());
        validateUpload(biz, file, original);
        String rel = biz + FileConstants.SEP_PATH + OaTime.today().format(OaTime.YYYYMM) + FileConstants.SEP_PATH
                + UUID.randomUUID().toString().replace(FileConstants.SEP_DASH, EMPTY).substring(0, 12)
                + FileConstants.UNSAFE_SUB + safeName(original) + safeExt(original);
        Path target = root.resolve(rel).normalize();
        try (InputStream in = file.getInputStream()) {
            Files.createDirectories(target.getParent());
            Files.copy(in, target);
        } catch (IOException e) {
            throw FileErrorCode.WRITE_FAILED.of();
        }
        Long uploaderId = ActorUtils.idOrNull();
        if (uploaderId != null) {
            try {
                ownerWriter.record(rel, biz, uploaderId);
            } catch (RuntimeException | Error e) {
                try {
                    Files.deleteIfExists(target);
                } catch (IOException cleanupEx) {
                    log.warn(FileConstants.LOG_DELETE_FAILED, rel, cleanupEx);
                }
                throw e;
            }
        }
        String type = file.getContentType() == null ? EMPTY : file.getContentType();
        return new Stored(rel, original, file.getSize(), type);
    }

    private void validateUpload(String biz, MultipartFile file, String original) {
        String ext = cleanExt(original);
        // 乙4: 供应商材料域设窄扩展名白名单 (清洗后 ext 比对, 无扩展名同拒)
        if (FileConstants.BIZ_SUPPLIER.equals(biz)) {
            if (!FileConstants.SUPPLIER_UPLOAD_EXTS.contains(ext)) {
                throw FileErrorCode.TYPE_NOT_ALLOWED.of();
            }
        } else if (FileConstants.BIZ_PERSONNEL.equals(biz)) {
            // V142 人事材料附件: 图片/pdf/office 文档, 单文件 ≤ 上限 (oa.upload.* 可调)
            if (!FileConstants.PERSONNEL_UPLOAD_EXTS.contains(ext)) {
                throw FileErrorCode.PERSONNEL_TYPE_NOT_ALLOWED.of();
            }
            if (file.getSize() > fileProps.personnelMaxFileMb() * 1024L * 1024L) {
                throw FileErrorCode.TOO_LARGE.of();
            }
        } else if (FileConstants.BIZ_CHECKIN.equals(biz)) {
            // V173 App 打卡照片: 单文件 ≤ 上限 (扩展名已在打卡端点按 CHK-1004 精判, 此处只兜体积)
            if (file.getSize() > fileProps.checkinMaxFileMb() * 1024L * 1024L) {
                throw FileErrorCode.TOO_LARGE.of();
            }
        } else {
            // ADR 0023 其余 9 域: 无扩展名拒 + 高危可执行/脚本黑名单硬拒 (优先于白名单) + 可配置宽白名单
            if (ext.isEmpty()
                    || FileConstants.DENIED_UPLOAD_EXTS.contains(ext)
                    || (!FileConstants.DEFAULT_ALLOWED_UPLOAD_EXTS.contains(ext)
                            && !extraAllowedExts.contains(ext))) {
                throw FileErrorCode.TYPE_NOT_ALLOWED.of();
            }
        }
    }

    /** 派生件落盘 (打卡缩略图等): 调用方给的是 store 生成形状的路径 (同 REL_PATH 复核, 结构上防越根),
     *  内容由业务域自己编码; 形状不符折 FILE-0001, 写失败折 FILE-0004 */
    public String writeDerived(String relPath, byte[] content) {
        Path target = RelPathGuard.resolveIn(root, REL_PATH, relPath, FileErrorCode.LOST);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException e) {
            throw FileErrorCode.WRITE_FAILED.of();
        }
        return relPath;
    }

    /** 上传根 (绝对 normalize; 预览缓存目录 = 其下 preview-cache/) */
    public Path uploadRoot() {
        return root;
    }

    /** 相对路径 → 磁盘文件; 形状不符或文件不在一律 FILE-0001 (不把 NoSuchFile 漏成 500) */
    public StoredFile resolve(String relPath) {
        Path target = RelPathGuard.requireFile(
                RelPathGuard.resolveIn(root, REL_PATH, relPath, FileErrorCode.LOST),
                FileErrorCode.LOST);
        long size;
        try {
            size = Files.size(target);
        } catch (IOException e) {
            throw FileErrorCode.LOST.of();
        }
        String diskName = target.getFileName().toString();
        // 磁盘名 = <12hex>_<原名>, 下载名取回用户视角的原名 (相对路径本身不下发给浏览器当文件名)
        return new StoredFile(target, diskName.substring(FileConstants.UUID_NAME_PREFIX_LEN), size);
    }

    /** 删落盘文件 (KB4 公司资料物理删): 形状校验同 resolve 纪律 (入库路径可能被改写),
     *  不在/已删/形状不符都算成功 —— 目标态是「盘上没有它」, 记 log 不阻断行删除 */
    public void delete(String relPath) {
        Optional<Path> found = RelPathGuard.findIn(root, REL_PATH, relPath);
        if (found.isEmpty()) {
            log.warn(FileConstants.LOG_DELETE_BAD_PATH, relPath);
            return;
        }
        try {
            boolean gone = Files.deleteIfExists(found.get());
            if (!gone) {
                log.info(FileConstants.LOG_DELETE_MISSING, relPath);
            }
        } catch (IOException e) {
            log.warn(FileConstants.LOG_DELETE_FAILED, relPath, e);
        }
    }

    /** 下载组装: 二进制直出不走 R envelope; 非法路径/缺文件已由 resolve 折 FILE-0001 */
    public ResponseEntity<Resource> download(String relPath) {
        StoredFile file = resolve(relPath);
        return DownloadSupport.attachment(file.path(), file.size(), file.name(), mediaOf(file.name()));
    }

    /** 注: 预览分流已迁 {@link FilePreviewService} (原生 inline / Office 转 PDF / 回退三档);
     *  download 仍走本类 (attachment 原字节零变化) */

    /** 通用二进制兜底前的媒体类型推断 (扩展名 → MediaType, 未知折通用流; 预览分流同源) */
    static MediaType mediaOf(String name) {
        return MediaTypeFactory.getMediaType(name).orElse(MediaType.APPLICATION_OCTET_STREAM);
    }

    /** 浏览器可能连路径一起给 (IE/部分表单), 只取末段 */
    private static String baseName(String raw) {
        if (!OaTexts.hasText(raw)) {
            return FileConstants.UNTITLED;
        }
        String slashed = raw.replace('\\', '/');
        return OaTexts.trim(slashed.substring(slashed.lastIndexOf('/') + 1));
    }

    private static String safeName(String original) {
        int dot = original.lastIndexOf('.');
        String head = dot > 0 ? original.substring(0, dot) : original;
        String cleaned = OaTexts.trim(UNSAFE.matcher(head).replaceAll(FileConstants.UNSAFE_SUB).replace(FileConstants.DOT, FileConstants.UNSAFE_SUB));
        return cleaned.isEmpty() ? FileConstants.UNTITLED : truncate(cleaned, 100);
    }

    private static String safeExt(String original) {
        String ext = cleanExt(original);
        return ext.isEmpty() ? EMPTY : FileConstants.DOT + ext;
    }

    /** 清洗后的裸扩展名 (小写、仅字母数字 ≤8; 无/非法 = 空串) —— 落盘后缀与白名单比对的同一判定 */
    private static String cleanExt(String original) {
        int dot = original.lastIndexOf('.');
        if (dot < 0 || dot == original.length() - 1) {
            return EMPTY;
        }
        String ext = original.substring(dot + 1).toLowerCase();
        return EXT.matcher(ext).matches() ? ext : EMPTY;
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    /** 落盘结果 (path = 入库相对路径, name = 用户视角原名, type = 归一后 contentType) */
    public record Stored(String path, String name, long size, String type) {
    }

    /** 下载解析结果 */
    public record StoredFile(Path path, String name, long size) {
    }
}
