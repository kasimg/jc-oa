package com.jc.oa.system.config.service;

import com.jc.oa.system.config.SysConfigErrorCode;
import org.springframework.stereotype.Component;

/**
 * 补卡参数校验闸 (红线 I 节 24: 规则块外置, ConfigService 只留单行委托; 2026-12-15 补卡时限刀):
 * 时限天数 ≥0 整数 (0 = 仅当天, 与组级 patch_card_days 同值域, 照 ATT-1103 口径);
 * 仅限当月开关只收布尔。全局默认值不在此闸 (读侧缺行/脏值保守回落, 见 AttendanceApprovalPropsQuery)。
 */
@Component
public class PatchCardConfigValidator {

    /** 天数闸: null/负值拒 SYS-0064, 回原值 */
    public int checkDays(Integer days) {
        if (days == null || days < 0) {
            throw SysConfigErrorCode.PATCH_CARD_DAYS_INVALID.of();
        }
        return days;
    }

    /** 开关闸: null 拒 SYS-0065, 回原值 */
    public boolean checkCurrentMonth(Boolean required) {
        if (required == null) {
            throw SysConfigErrorCode.PATCH_CARD_CURRENT_MONTH_INVALID.of();
        }
        return required;
    }
}