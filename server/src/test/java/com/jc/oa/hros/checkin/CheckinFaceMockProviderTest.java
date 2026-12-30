package com.jc.oa.hros.checkin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.jc.oa.common.config.OaProps;
import com.jc.oa.hros.checkin.service.CheckinFaceMockProvider;
import java.math.BigDecimal;
import com.jc.oa.hros.checkin.CheckinProps;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Mock 人脸通道行为钉 (二刀立 provider 抽象后的默认通道): 可用性恒真、比对恒 0.92、
 * 活体恒通过、阈值判定走真实 oa.faceThreshold 配置 —— 链路点亮且行为可预期。
 */
class CheckinFaceMockProviderTest {

    @SuppressWarnings("unchecked")
    private CheckinFaceMockProvider provider(int threshold) {
        OaProps props = Mockito.mock(OaProps.class);
        when(props.faceThreshold()).thenReturn(threshold);
        return new CheckinFaceMockProvider(props, new CheckinProps(new BigDecimal("100"), 120, 60,
                3L, 500, 300, 300, new BigDecimal("0.92")));
    }

    @Test
    @DisplayName("通道恒可用 (mock 无外部依赖)")
    void alwaysAvailable() {
        assertThat(provider(70).available()).isTrue();
    }

    @Test
    @DisplayName("比对恒 0.92 通过 (默认阈值 70), 链路点亮不误拒")
    void compareConstantAndPass() {
        CheckinFaceMockProvider provider = provider(70);
        assertThat(provider.compare(new byte[] {1}, new byte[] {2}))
                .isEqualTo(Optional.of(new BigDecimal("0.92")));
        assertThat(provider.pass(new BigDecimal("0.92"))).isTrue();
    }

    @Test
    @DisplayName("阈值高于 0.92 分值时如实判不通过 (0 分制口径不被 mock 掩盖)")
    void thresholdRespected() {
        assertThat(provider(95).pass(new BigDecimal("0.92"))).isFalse();
    }

    @Test
    @DisplayName("活体恒通过 (mock 阶段活检不挡人)")
    void livenessAlwaysPass() {
        assertThat(provider(70).detectLiveness(new byte[] {1})).isEqualTo(Optional.of(Boolean.TRUE));
    }
}
