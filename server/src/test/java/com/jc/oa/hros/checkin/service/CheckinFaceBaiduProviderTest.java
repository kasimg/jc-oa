package com.jc.oa.hros.checkin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.hros.checkin.CheckinFaceProps;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * 百度 V3 人脸通道行为钉: 可用性双密钥闸、回包解析 (相似度/活体分/合成图分)、
 * HIGH 档活体裁决 —— 外呼不做真网络, 解析与阈值纯函数直测。
 */
class CheckinFaceBaiduProviderTest {

    private CheckinFaceBaiduProvider provider(String apiKey, String secretKey) {
        OaProps props = Mockito.mock(OaProps.class);
        when(props.faceBaiduApiKey()).thenReturn(apiKey);
        when(props.faceBaiduSecretKey()).thenReturn(secretKey);
        return new CheckinFaceBaiduProvider(props, new CheckinFaceProps(
                "https://faceid.tencentcloudapi.com", 3000, 8000,
                new BigDecimal("0.9"), new BigDecimal("0.00048")));
    }

    @Test
    @DisplayName("双密钥齐备才可用 (任一为空 = 通道静默禁用)")
    void availableNeedsBothKeys() {
        assertThat(provider("ak", "sk").available()).isTrue();
        assertThat(provider("", "sk").available()).isFalse();
        assertThat(provider("ak", "").available()).isFalse();
    }

    @Test
    @DisplayName("未配置密钥时比对直接降级 (不出网, 返回 empty)")
    void compareSkipsWhenUnavailable() {
        assertThat(provider("", "").compare(new byte[] {1}, new byte[] {2}))
                .isEmpty();
    }

    @Test
    @DisplayName("比对回包解析: score 95.32 → 相似度 0.9532")
    void similarityParsed() throws Exception {
        CheckinFaceBaiduProvider provider = provider("ak", "sk");
        String body = "{\"error_code\":0,\"result\":{\"score\":95.32}}";
        assertThat(provider.similarity(result(body)))
                .isEqualTo(Optional.of(new BigDecimal("0.9532")));
    }

    @Test
    @DisplayName("比对回包缺 score = empty (不参与判定)")
    void similarityMissingScore() throws Exception {
        String body = "{\"error_code\":0,\"result\":{}}";
        assertThat(provider("ak", "sk").similarity(result(body))).isEmpty();
    }

    @Test
    @DisplayName("活体 HIGH 档: 0.95+合成图分低 = 真人; 0.85 = 拒; 合成图分高 = 拒")
    void livenessHighThreshold() throws Exception {
        CheckinFaceBaiduProvider provider = provider("ak", "sk");
        assertThat(provider.livenessVerdict(liveness(0.95, 0.0001)))
                .isEqualTo(Optional.of(Boolean.TRUE));
        assertThat(provider.livenessVerdict(liveness(0.85, 0.0001)))
                .isEqualTo(Optional.of(Boolean.FALSE));
        assertThat(provider.livenessVerdict(liveness(0.95, 0.001)))
                .isEqualTo(Optional.of(Boolean.FALSE));
    }

    @Test
    @DisplayName("活体回包缺 face_liveness = empty (不参与判定)")
    void livenessMissingScore() throws Exception {
        String body = "{\"error_code\":0,\"result\":{\"face_list\":[{\"spoofing\":0.0001}]}}";
        assertThat(provider("ak", "sk").livenessVerdict(result(body))).isEmpty();
    }

    private JsonNode result(String body) throws Exception {
        return OaJsonb.mapper().readTree(body).path("result");
    }

    private JsonNode liveness(double live, double spoof) throws Exception {
        String body = "{\"error_code\":0,\"result\":{\"face_liveness\":" + live
                + ",\"face_list\":[{\"spoofing\":" + spoof + "}]}}";
        return result(body);
    }
}
