package com.jc.oa.common.file;

import com.jc.oa.common.base.OaTexts;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Office 懒转 PDF 预览件 (任务计划 2026-12-22 §3.2/3.3): {@code soffice --headless --convert-to pdf}
 * 产 PDF 落 {@code <oa.upload-dir>/preview-cache/<sha256(relPath)>.pdf} (临时文件 + move 原子发布),
 * 每次转换独立临时 UserInstallation profile (finally 清理), 超时整棵进程树强杀;
 * 缺 soffice 告警一次, 失败/超时一律返回 empty 由调用方回退 attachment 原字节 (不抛 500)。
 *
 * <p>shortcut: 源文件删除不主动清缓存 (孤儿 PDF 留盘), 缓存清理任务另立刀。</p>
 */
@Slf4j
@Component
public class OfficePreviewSupport {

    /** 缓存目录名 (与 oa.upload-dir 同盘) */
    private static final String CACHE_DIR_NAME = "preview-cache";

    /** 独立临时 profile 实参前缀 (soffice 语法: file:// 后的绝对路径) */
    private static final String PROFILE_ARG = "-env:UserInstallation=file://";
    private static final String SOFFICE_TARGET = "pdf";
    private static final long KILL_WAIT_SECONDS = 5;

    private final Path cacheDir;
    private final PreviewProps props;

    /** 缺 soffice 只告警一次 (每次预览都刷日志无意义) */
    private final AtomicBoolean missingWarned = new AtomicBoolean();

    public OfficePreviewSupport(FileStore store, PreviewProps props) {
        this.cacheDir = store.uploadRoot().resolve(CACHE_DIR_NAME);
        this.props = props;
    }

    /** Office 预览件: 命中缓存直接返回, 否则现转; 缺 soffice/失败/超时 = empty (回退原字节) */
    public Optional<Path> pdfFor(String relPath, Path source) {
        Path cached = cacheDir.resolve(sha256(relPath) + ".pdf");
        if (Files.isRegularFile(cached)) {
            return Optional.of(cached);
        }
        Optional<Path> bin = sofficeBin();
        return bin.isEmpty() ? Optional.empty() : convert(bin.get(), source, cached);
    }

    /** soffice 定位: 含路径按路径判可执行, 裸名扫 PATH; 找不到告警一次后空 */
    private Optional<Path> sofficeBin() {
        String bin = props.sofficeBin();
        if (!OaTexts.hasText(bin)) {
            return missing();
        }
        if (bin.contains(File.separator)) {
            Path path = Paths.get(bin);
            return Files.isExecutable(path) ? Optional.of(path) : missing();
        }
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String dir : pathEnv.split(File.pathSeparator)) {
                Path candidate = Paths.get(dir).resolve(bin);
                if (Files.isExecutable(candidate)) {
                    return Optional.of(candidate);
                }
            }
        }
        return missing();
    }

    /** 单次转换: 临时目录 (独立 profile + 输出目录) finally 全清, 产物原子发布到缓存路径 */
    private Optional<Path> convert(Path bin, Path source, Path cached) {
        Path workDir = null;
        try {
            workDir = Files.createTempDirectory("oa-preview-");
            Path profile = workDir.resolve("profile");
            Path outDir = workDir.resolve("out");
            Files.createDirectories(outDir);
            Process process = new ProcessBuilder(bin.toString(), "--headless", "--convert-to",
                    SOFFICE_TARGET, "--outdir", outDir.toString(), PROFILE_ARG + profile, source.toString())
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(props.timeoutSeconds(), TimeUnit.SECONDS)) {
                killTree(process);
                log.warn("预览转换超时 {}s 已强杀: {}", props.timeoutSeconds(), source.getFileName());
                return Optional.empty();
            }
            if (process.exitValue() != 0) {
                log.warn("预览转换退出非 0 ({}): {}", process.exitValue(), source.getFileName());
                return Optional.empty();
            }
            Path produced = outDir.resolve(baseName(source) + ".pdf");
            if (!Files.isRegularFile(produced) || Files.size(produced) == 0) {
                log.warn("预览转换无产物: {}", source.getFileName());
                return Optional.empty();
            }
            publish(produced, cached);
            return Optional.of(cached);
        } catch (IOException e) {
            log.warn("预览转换 IO 失败, 回退下载: {}", source.getFileName(), e);
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("预览转换被中断, 回退下载: {}", source.getFileName());
            return Optional.empty();
        } finally {
            deleteTree(workDir);
        }
    }

    /** 超时强杀整棵进程树 (soffice 派生子孙进程, 只杀直系会留孤儿继续跑) */
    private static void killTree(Process process) throws InterruptedException {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        process.waitFor(KILL_WAIT_SECONDS, TimeUnit.SECONDS);
    }

    /** 缓存原子发布: 先写同目录临时文件再 move, 并发预览同文件只见完整 PDF */
    private void publish(Path produced, Path cached) throws IOException {
        Files.createDirectories(cacheDir);
        Path tmp = Files.createTempFile(cacheDir, "tmp-", ".pdf");
        try {
            Files.copy(produced, tmp, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(tmp, cached, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                log.debug("原子 move 不支持, 退化为普通 move: {}", cached);
                Files.move(tmp, cached, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** 临时目录 (profile + 输出) 用完即清; 清理失败只留痕不阻断预览 */
    private static void deleteTree(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    log.warn("预览临时文件清理失败: {}", path, e);
                }
            });
        } catch (IOException e) {
            log.warn("预览临时目录清理失败: {}", dir, e);
        }
    }

    /** 缓存密钥 = 源相对路径 sha256 (与盘上 12hex 随机名解耦, 同名不同路径不串缓存) */
    private static String sha256(String relPath) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(relPath.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    /** 产物名 = 源文件名去扩展名 + .pdf (soffice 输出命名口径) */
    private static String baseName(Path source) {
        String name = source.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** 缺 soffice 告警一次后返回空 */
    private Optional<Path> missing() {
        if (missingWarned.compareAndSet(false, true)) {
            log.warn("预览转换不可用: 未找到 soffice ({}), Office 预览降级为下载", props.sofficeBin());
        }
        return Optional.empty();
    }
}
