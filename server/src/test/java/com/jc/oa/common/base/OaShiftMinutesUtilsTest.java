package com.jc.oa.common.base;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 班次分钟折算共享单源纯单测 (V220 班次模型精简刀): 钉住「上午 = 上班起→午休起,
 * 下午 = 午休止→下班止, 半天不等值」口径 —— 4.5h 之谜 (半天兜底折错段) 的防回潮钉。
 */
class OaShiftMinutesUtilsTest {

    /** 固定班: 09:00~18:00 + 午休 12:00~13:30 (公司标准班) */
    private static final LocalTime S9 = LocalTime.of(9, 0);
    private static final LocalTime E18 = LocalTime.of(18, 0);
    private static final LocalTime R12 = LocalTime.of(12, 0);
    private static final LocalTime R1330 = LocalTime.of(13, 30);

    @Test
    @DisplayName("标准班派生: 全天 450 / 上午 180 / 下午 270, 上午+下午=全天")
    void standardShiftHalvesUnequal() {
        assertThat(OaShiftMinutesUtils.fullDayMinutes(S9, E18, R12, R1330)).isEqualTo(450);
        assertThat(OaShiftMinutesUtils.amMinutes(S9, E18, R12, R1330)).isEqualTo(180);
        assertThat(OaShiftMinutesUtils.pmMinutes(S9, E18, R12, R1330)).isEqualTo(270);
    }

    @Test
    @DisplayName("午休缺/越界: 不扣午休, 上班区间 540 对半 270/270 (内存构造防御, DB CHECK 钉午休必配)")
    void missingOrOutOfRangeRestHalves() {
        assertThat(OaShiftMinutesUtils.fullDayMinutes(S9, E18, null, null)).isEqualTo(540);
        assertThat(OaShiftMinutesUtils.amMinutes(S9, E18, null, null)).isEqualTo(270);
        assertThat(OaShiftMinutesUtils.pmMinutes(S9, E18, null, null)).isEqualTo(270);
        assertThat(OaShiftMinutesUtils.amMinutes(S9, E18, LocalTime.of(8, 0), LocalTime.of(9, 30)))
                .isEqualTo(270);
    }

    @Test
    @DisplayName("缺班折 0 (休息班/占位行)")
    void missingShiftZero() {
        assertThat(OaShiftMinutesUtils.fullDayMinutes(null, E18, R12, R1330)).isZero();
        assertThat(OaShiftMinutesUtils.fullDayMinutes(S9, null, R12, R1330)).isZero();
        assertThat(OaShiftMinutesUtils.amMinutes(null, null, null, null)).isZero();
    }

    @Test
    @DisplayName("区间重叠扣午休: 17:00~20:00 → 60; 11:00~14:00 → 180−90=90; 18:00 后 → 0 (加班 C4 口径)")
    void minutesWithinSubtractsRest() {
        assertThat(OaShiftMinutesUtils.minutesWithin(S9, E18, R12, R1330,
                LocalTime.of(17, 0), LocalTime.of(20, 0))).isEqualTo(60);
        assertThat(OaShiftMinutesUtils.minutesWithin(S9, E18, R12, R1330,
                LocalTime.of(11, 0), LocalTime.of(14, 0))).isEqualTo(90);
        assertThat(OaShiftMinutesUtils.minutesWithin(S9, E18, R12, R1330,
                LocalTime.of(18, 0), LocalTime.of(20, 0))).isZero();
    }
}
