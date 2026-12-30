package com.jc.oa.hros.approval;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 审批域结构上限参数 (oa.approval.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变。
 */
@Validated
@ConfigurationProperties(prefix = "oa.approval")
public record ApprovalProps(

        /** 审批单附件数上限 (个) */
        @DefaultValue("10") @Min(1) int attachMaxFiles,

        /** 审批链长度上限 (级) */
        @DefaultValue("10") @Min(1) int chainMaxSize,

        /** 时长折算上限天 (路由条件防呆; 法定产假 128+难产15+多胞胎×15 ≈ 190 天) */
        @DefaultValue("200") @Min(1) int maxDurationDays) {
}
