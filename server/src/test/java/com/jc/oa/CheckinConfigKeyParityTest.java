package com.jc.oa;

import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.system.SystemConstants;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 可疑打卡通知接收人配置键双源校验 (红线 19b: 消费域自持别域词值必须配 parity 钉):
 * CheckinConstants 自持副本与 system 域单源逐值一致, 改键两处必须同步, 漂移即红
 * (照 FileBizPointParityTest 形状; 测试代码不受 import 闸限制)。
 */
class CheckinConfigKeyParityTest {

    @Test
    void suspiciousNotifyUsersKeyMatchesSystemConstants() {
        assertThat(CheckinConstants.SUSPICIOUS_NOTIFY_USERS_KEY)
                .isEqualTo(SystemConstants.CHECKIN_SUSPICIOUS_NOTIFY_USERS_KEY);
    }

    @Test
    void photoRequiredKeyMatchesSystemConstants() {
        assertThat(CheckinConstants.CHECKIN_PHOTO_REQUIRED_KEY)
                .isEqualTo(SystemConstants.CHECKIN_PHOTO_REQUIRED_KEY);
    }

    @Test
    void livenessRequiredKeyMatchesSystemConstants() {
        assertThat(CheckinConstants.CHECKIN_LIVENESS_REQUIRED_KEY)
                .isEqualTo(SystemConstants.CHECKIN_LIVENESS_REQUIRED_KEY);
    }

    @Test
    void locationProviderKeyMatchesSystemConstants() {
        assertThat(CheckinConstants.CHECKIN_LOCATION_PROVIDER_KEY)
                .isEqualTo(SystemConstants.CHECKIN_LOCATION_PROVIDER_KEY);
    }

    @Test
    void locationProviderValuesMatchSystemConstants() {
        assertThat(CheckinConstants.LOCATION_PROVIDER_AMAP)
                .isEqualTo(SystemConstants.CHECKIN_LOCATION_PROVIDER_AMAP);
        assertThat(CheckinConstants.LOCATION_PROVIDER_SYSTEM)
                .isEqualTo(SystemConstants.CHECKIN_LOCATION_PROVIDER_SYSTEM);
    }

    @Test
    void configFalseMatchesSystemConstants() {
        assertThat(CheckinConstants.CONFIG_FALSE)
                .isEqualTo(SystemConstants.CONFIG_FALSE);
    }
}