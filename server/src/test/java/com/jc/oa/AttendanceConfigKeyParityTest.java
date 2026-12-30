package com.jc.oa;

import com.jc.oa.hros.attendance.AttendancePatchCardConstants;
import com.jc.oa.system.SystemConstants;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 补卡时限配置键/默认值双源校验 (红线 19b: 消费域自持别域词值必须配 parity 钉):
 * AttendancePatchCardConstants 自持副本与 system 域单源逐值一致, 改键/改默认值两处必须同步,
 * 漂移即红 (照 CheckinConfigKeyParityTest/FileBizPointParityTest 形状; 测试代码不受 import 闸限制)。
 */
class AttendanceConfigKeyParityTest {

    @Test
    void patchCardConfigKeysAndDefaultMatchSystemConstants() {
        assertThat(AttendancePatchCardConstants.PATCH_CARD_DAYS_KEY)
                .isEqualTo(SystemConstants.PATCH_CARD_DAYS_KEY);
        assertThat(AttendancePatchCardConstants.PATCH_CARD_CURRENT_MONTH_ONLY_KEY)
                .isEqualTo(SystemConstants.PATCH_CARD_CURRENT_MONTH_ONLY_KEY);
        assertThat(AttendancePatchCardConstants.PATCH_CARD_DAYS_DEFAULT)
                .isEqualTo(SystemConstants.PATCH_CARD_DAYS_DEFAULT);
    }
}