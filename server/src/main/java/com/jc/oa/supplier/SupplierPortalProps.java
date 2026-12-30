package com.jc.oa.supplier;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 供应商门户参数 (oa.supplier-portal.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变; 锁定策略独立于主站 oa.auth.*。
 */
@Validated
@ConfigurationProperties(prefix = "oa.supplier-portal")
public record SupplierPortalProps(

        /** 门户登录密码连续错误次数达该值 → 锁定 */
        @DefaultValue("5") @Min(1) int maxWrongCount,

        /** 门户锁定时长 (分钟) */
        @DefaultValue("10") @Min(1) long lockMinutes,

        /** 邀约 token 有效期 (天) */
        @DefaultValue("7") @Min(1) long inviteTokenTtlDays) {
}
