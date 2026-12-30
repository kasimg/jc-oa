package com.jc.oa.hros.attendance;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 考勤口径参数 (oa.attendance.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变; 年假配给 cron 属「改一次忘三年」留在代码不动。
 */
@Validated
@ConfigurationProperties(prefix = "oa.attendance")
public record AttendanceProps(

        /** 日工时口径 (小时; 考勤与审批时长折算共用单值) */
        @DefaultValue("8") @DecimalMin("1") @DecimalMax("24") BigDecimal hoursPerDay,

        /** 迟到计次门槛 (分钟, 当日迟到 ≥ 该值记 1 次) */
        @DefaultValue("5") @Min(0) int lateCountMinutes,

        /** 迟到连续计次档 (1~计次门槛分钟连续该值个工作日记 1 次) */
        @DefaultValue("3") @Min(1) int lateStreakDays,

        /** 满勤日分钟回落 (调休折分钟等场景班次缺失时按该值; 应 = hours-per-day × 60 同步调) */
        @DefaultValue("480") @Min(1) int fallbackDayMinutes,

        // ==== 年假自动配给政策 (首配分界 + 病假超档年资档; 年资档表本身仍存方案 seniority_tiers) ====

        /** 首配特例分界月: 上年入职者报到在该月日 (含) 前配 early 档天数 */
        @DefaultValue("7") @Min(1) @Max(12) int annualFirstSplitMonth,

        /** 首配特例分界日 */
        @DefaultValue("1") @Min(1) @Max(31) int annualFirstSplitDay,

        /** 首配天数: 分界前入职 (天) */
        @DefaultValue("5") @DecimalMin("0") BigDecimal annualFirstDaysEarly,

        /** 首配天数: 分界后入职 (天) */
        @DefaultValue("3") @DecimalMin("0") BigDecimal annualFirstDaysLate,

        /** 病假超档年资界一 (司龄 < 该值用 months1 档) */
        @DefaultValue("10") @Min(1) int annualSickBarYears1,

        /** 病假超档年资界二 (司龄 < 该值用 months2 档, ≥ 用 months3 档) */
        @DefaultValue("20") @Min(1) int annualSickBarYears2,

        /** 病假超档月数上限: 司龄 < years1 档 */
        @DefaultValue("2") @DecimalMin("0") BigDecimal annualSickBarMonths1,

        /** 病假超档月数上限: 司龄 [years1, years2) 档 */
        @DefaultValue("3") @DecimalMin("0") BigDecimal annualSickBarMonths2,

        /** 病假超档月数上限: 司龄 ≥ years2 档 (上年度病假月数超档 = 当年 0 天) */
        @DefaultValue("4") @DecimalMin("0") BigDecimal annualSickBarMonths3,

        /** 病假折天基准 (上年度病假折天 ÷ 该值 = 病假月数, 拍板口径直加 ÷30) */
        @DefaultValue("30") @DecimalMin("1") BigDecimal sickDaysPerMonth,

        /** 补卡月度上限: 员工发起按补卡日期所在自然月已批+在途计数, ≥ 该值拒 (0 = 不限; 人事补录不受限) */
        @DefaultValue("5") @Min(0) int patchCardMonthlyLimit,

        /** 自助请假试算自然日跨度上限 (镜像审批发起口 APR-1083 防呆, 防读端点被超长区间拖成逐日查库;
         *  默认值须与 oa.approval.max-duration-days 同值, 改值两处对齐) */
        @DefaultValue("200") @Min(1) int estimateMaxNaturalDays) {
}
