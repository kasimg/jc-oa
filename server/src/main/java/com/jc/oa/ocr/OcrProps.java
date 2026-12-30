package com.jc.oa.ocr;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 通用图片识别提取调优参数 (oa.ocr.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变; GLM 密钥/模型/地址仍在 OaProps (oa.glm-*)。
 */
@Validated
@ConfigurationProperties(prefix = "oa.ocr")
public record OcrProps(

        /** 送识别前图片长边压缩上限 (像素) */
        @DefaultValue("1600") @Min(100) int sendMaxPx,

        /** GLM 外呼连接超时 (毫秒) */
        @DefaultValue("5000") @Min(100) int connectTimeoutMs,

        /** GLM 外呼读超时 (毫秒; 视觉模型推理偏慢, 60s 起步) */
        @DefaultValue("60000") @Min(1000) int readTimeoutMs) {
}
