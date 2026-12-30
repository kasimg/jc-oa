package com.jc.oa.common.file;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 统一预览转 PDF 配置 (oa.preview.*, 改配置重启生效): soffice 缺省裸名 {@code soffice}
 * (走 PATH); 单次转换超时缺省 30s (集成测试设 1s 验超时强杀)。缓存目录固定
 * {@code <oa.upload-dir>/preview-cache} 不另配。
 */
@Validated
@ConfigurationProperties(prefix = "oa.preview")
public record PreviewProps(

        /** soffice 可执行 (含路径按路径判可执行; 找不到告警一次并降级 attachment 原字节) */
        @DefaultValue("soffice") String sofficeBin,

        /** 单次转换超时秒数 (超时整棵子进程树强杀 + 清临时 profile) */
        @DefaultValue("30") @Min(1) int timeoutSeconds) {
}
