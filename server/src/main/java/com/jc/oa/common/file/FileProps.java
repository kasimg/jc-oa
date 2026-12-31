package com.jc.oa.common.file;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 附件按业务域的大小闸与扩展白名单 (oa.upload.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变; 全局 multipart 闸仍在 spring.servlet.multipart (30MB)。
 * 人事/打卡两键的前端同值经 /api/config 下发 (param.upload.*)。
 */
@Validated
@ConfigurationProperties(prefix = "oa.upload")
public record FileProps(

        /** 人事档案单文件上限 (MB; 前端 upload.ts PERSONNEL_MAX_FILE_MB 兜底同值) */
        @DefaultValue("10") @Min(1) @Max(30) int personnelMaxFileMb,

        /** 打卡附件单文件上限 (MB) */
        @DefaultValue("10") @Min(1) @Max(30) int checkinMaxFileMb,

        /** 其余 9 域宽白名单追加合法后缀 (逗号分隔或 YAML 列表; 小写无点, 黑名单永远优先) */
        @DefaultValue("") List<String> extraAllowedExts) {

    public Set<String> normalizedExtraAllowedExts() {
        if (extraAllowedExts == null || extraAllowedExts.isEmpty()) {
            return Set.of();
        }
        return extraAllowedExts.stream()
                .filter(Objects::nonNull)
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .map(s -> s.startsWith(".") ? s.substring(1) : s)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }
}
