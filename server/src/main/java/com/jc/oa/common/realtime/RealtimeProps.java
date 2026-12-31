package com.jc.oa.common.realtime;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 实时事件通道配置 (oa.realtime.*, 改配置重启生效):
 * 限制单用户并发 SSE 连接上限, 防多标签或半开连接持续堆积。
 */
@Validated
@ConfigurationProperties(prefix = "oa.realtime")
public record RealtimeProps(

        /** 单用户最大并发 SSE 连接数 (缺省 8; 超限时踢出最早建立的连接) */
        @DefaultValue("8") @Min(1) int maxConnectionsPerUser) {
}
