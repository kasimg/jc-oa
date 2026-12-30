package com.jc.oa.common.file;

import com.jc.oa.common.web.ErrorCode;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 导出/导入文件相对路径安全校验单源 (收编 FileStore 与 Org/Personnel/Attendance 三个导出
 * FileStore 各自复制的「形状正则 → resolve/normalize → startsWith 根内」三步):
 * 入库/下发路径可能被改写, 读侧一律按调用方声明的形状正则逐字符复核, 再 normalize 后
 * 二次确认仍在根目录内 —— 防逃逸语义全仓只有这一份。
 *
 * <p>URL 解码形只有 attendance 下载一处真实契约 (前端下发编码后路径), 收编为显式方法,
 * 不做布尔参数开关。</p>
 */
public final class RelPathGuard {

    private RelPathGuard() {
    }

    /** 形状 + 根内校验, 返回 normalize 后的目标路径; 形状不符/越根按调用方错误码抛 */
    public static Path resolveIn(Path root, Pattern shape, String relPath, ErrorCode onBad) {
        if (relPath == null || !shape.matcher(relPath).matches()) {
            throw onBad.of();
        }
        Path target = root.resolve(relPath).normalize();
        if (!target.startsWith(root)) {
            throw onBad.of();
        }
        return target;
    }

    /** 解码并规范化相对路径，校验其严格归属指定目录前缀（防穿越与跨目录读取） */
    public static String normalizeDecodedInPrefix(String relPath, String requiredPrefix, ErrorCode onBad) {
        if (relPath == null || relPath.isBlank()) {
            throw onBad.of();
        }
        final String decoded;
        try {
            decoded = URLDecoder.decode(relPath, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw onBad.of();
        }
        String normalized = Path.of(decoded).normalize().toString().replace('\\', '/');
        if (!normalized.startsWith(requiredPrefix) || normalized.contains("..")) {
            throw onBad.of();
        }
        return normalized;
    }

    /** 前置 URL 解码版 (attendance 契约); 畸形编码沿用 URLDecoder 原行为抛 IllegalArgument */
    public static Path resolveInDecoded(Path root, Pattern shape, String relPath, ErrorCode onBad) {
        String decoded = relPath == null ? null
                : URLDecoder.decode(relPath, StandardCharsets.UTF_8);
        return resolveIn(root, shape, decoded, onBad);
    }

    /** 文件存在性单步 (目录不算文件; 与形状/根内同折调用方错误码) */
    public static Path requireFile(Path target, ErrorCode onMissing) {
        if (!Files.isRegularFile(target)) {
            throw onMissing.of();
        }
        return target;
    }

    /** resolveIn 的软形态 (查无/越根不抛, 返回 empty —— delete 等「目标态」语义用; find 前缀 = 可空契约) */
    public static Optional<Path> findIn(Path root, Pattern shape, String relPath) {
        if (relPath == null || !shape.matcher(relPath).matches()) {
            return Optional.empty();
        }
        Path target = root.resolve(relPath).normalize();
        return target.startsWith(root) ? Optional.of(target) : Optional.empty();
    }
}
