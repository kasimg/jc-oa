package com.jc.oa.msg.notify;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * push 渠道调优参数 (oa.push.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变; 中继 URL/secret 开关仍在 OaProps (oa.push-relay-*)。
 */
@Validated
@ConfigurationProperties(prefix = "oa.push")
public record PushProps(

        /** 单批推送 cid 数上限 */
        @DefaultValue("100") @Min(1) int batchMax,

        /** 中继外呼连接超时 (毫秒) */
        @DefaultValue("5000") @Min(100) int connectTimeoutMs,

        /** 中继外呼读超时 (毫秒) */
        @DefaultValue("10000") @Min(100) int readTimeoutMs) {
}
