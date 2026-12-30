package com.jc.oa.system.config.service;

import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.config.SysConfigErrorCode;
import org.springframework.stereotype.Component;

/**
 * 打卡定位方式校验闸 (红线 I 节 24: 规则块外置, ConfigService 只留单行委托; 2026-12-24 定位方式切换刀):
 * 值域仅 amap (高德定位) / system (手机定位); 非法即拒 SYS-0067。
 */
@Component
public class CheckinLocationProviderValidator {

    /** 定位方式闸: 值域外拒 SYS-0067, 回原值 */
    public String checkProvider(String provider) {
        if (!SystemConstants.CHECKIN_LOCATION_PROVIDER_AMAP.equals(provider)
                && !SystemConstants.CHECKIN_LOCATION_PROVIDER_SYSTEM.equals(provider)) {
            throw SysConfigErrorCode.CHECKIN_LOCATION_PROVIDER_INVALID.of();
        }
        return provider;
    }
}