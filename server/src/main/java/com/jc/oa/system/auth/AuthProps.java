package com.jc.oa.system.auth;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 登录防爆破参数 (oa.auth.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变。供应商门户的独立档在 oa.supplier-portal.*。
 */
@Validated
@ConfigurationProperties(prefix = "oa.auth")
public record AuthProps(

        /** 密码连续错误次数达该值 → 锁定 */
        @DefaultValue("5") @Min(1) int maxWrongCount,

        /** 锁定时长 (分钟) */
        @DefaultValue("15") @Min(1) long lockMinutes) {
}
