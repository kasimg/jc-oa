package com.jc.oa.hros.payroll;

import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 算薪口径参数 (oa.payroll.*, 改配置重启生效; 全键注释见 application.yml, 台账见 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前 PayrollConstants「算薪口径」段同值, 不配置 = 行为不变;
 * 配置只放覆盖项, 错值启动即拦 ({@code @Validated})。
 * V283 老规则退役: 迟到/早退/缺卡三单价 (考勤折算引擎专用) 删除, 只剩月计薪天数
 * (自定义月计薪天数缺省与计时工资月工时回落值)。
 */
@Validated
@ConfigurationProperties(prefix = "oa.payroll")
public record PayrollProps(

        /** 月计薪天数 (组未配自定义天数时的缺省值; 计时工资月工时 = 该值 × 8) */
        @DefaultValue("21.75") @DecimalMin("1") BigDecimal monthWorkDays) {
}
