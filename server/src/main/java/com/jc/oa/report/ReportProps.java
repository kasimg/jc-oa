package com.jc.oa.report;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 汇报域结构上限参数 (oa.report.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变; 汇报扫描 cron 留在代码不动。
 */
@Validated
@ConfigurationProperties(prefix = "oa.report")
public record ReportProps(

        /** 汇报对象人数上限 (人; 前端同值经 /api/config 下发) */
        @DefaultValue("50") @Min(1) int maxReceivers,

        /** 汇报附件数上限 (个; 前端同值经 /api/config 下发) */
        @DefaultValue("10") @Min(1) int maxAttachments) {
}
