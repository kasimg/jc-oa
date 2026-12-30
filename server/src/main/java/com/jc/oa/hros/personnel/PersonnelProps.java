package com.jc.oa.hros.personnel;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 人事生命周期参数 (oa.personnel.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变; 人事清扫 cron 留在代码不动。
 */
@Validated
@ConfigurationProperties(prefix = "oa.personnel")
public record PersonnelProps(

        /** 试用期月数上限 (0~该值; 入职表单闸) */
        @DefaultValue("6") @Min(1) int probationMaxMonths,

        /** 回收站保留天数 (超期物理删) */
        @DefaultValue("30") @Min(1) int recycleKeepDays,

        /** 入职登记表 token 有效期 (天, 过期 HR 重发) */
        @DefaultValue("7") @Min(1) int entryLinkTtlDays,

        /** 试用到期提醒窗口 (应转正日距今 ≤ 该值天进入提醒列表) */
        @DefaultValue("30") @Min(1) int probationRemindDays) {
}
