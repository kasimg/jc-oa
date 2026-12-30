package com.jc.oa.wecom;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 企微客户群群发通道参数 (oa.wecom.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 凭据只走环境变量 (真值落目标机 server/dev-env.local, 永不进仓); 双空 = 调用折 WECOM-0001
 * 明确报错 (群发是用户主动动作, 不照 push 渠道那套静默禁用)。
 */
@Validated
@ConfigurationProperties(prefix = "oa.wecom")
public record WecomProps(

        /** 企业 CorpId (env WECOM_CORP_ID) */
        String corpId,

        /** 客户联系应用 Secret (env WECOM_SECRET) */
        String secret,

        /** 企微外呼连接超时 (毫秒) */
        @DefaultValue("5000") @Min(100) int connectTimeoutMs,

        /** 企微外呼读超时 (毫秒) */
        @DefaultValue("10000") @Min(100) int readTimeoutMs) {
}