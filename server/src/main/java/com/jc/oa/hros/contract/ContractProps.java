package com.jc.oa.hros.contract;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 合同到期窗口参数 (oa.contract.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 人事合同与电子合同两族共用一个「即将到期」窗口 (原两常量同值 30, 收编单源)。
 */
@Validated
@ConfigurationProperties(prefix = "oa.contract")
public record ContractProps(

        /** 即将到期窗口天数 (读时现算标注 + 过滤 + 统计同界) */
        @DefaultValue("30") @Min(1) int expiringSoonDays) {
}
