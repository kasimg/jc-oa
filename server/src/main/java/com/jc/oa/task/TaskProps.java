package com.jc.oa.task;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 任务域结构上限参数 (oa.task.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变; 任务扫描 cron 留在代码不动。
 */
@Validated
@ConfigurationProperties(prefix = "oa.task")
public record TaskProps(

        /** 单次下发负责人上限 (人; 前端同值经 /api/config 下发) */
        @DefaultValue("200") @Min(1) int maxAssignees,

        /** 临期提醒窗口 (小时, 「N 小时内到期」档) */
        @DefaultValue("24") @Min(1) long dueSoonHours) {
}
