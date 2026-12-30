package com.jc.oa.hros.checkin.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.CheckinFaceConstants;
import com.jc.oa.hros.checkin.CheckinFaceProps;
import com.jc.oa.hros.checkin.util.CheckinTc3Utils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.net.URI;

/**
 * 腾讯云人脸通道 (oa.face.provider=tencent): 1:1 比对接 CompareFace (TC3-HMAC-SHA256 签名, 服务端调用
 * —— App 不需要任何原生插件); 静态活体不提供 (普通版停新客、高精度版价差量级, 真活体等百度 V3 刀),
 * detectLiveness 恒 empty = 活体段不参与判定。
 *
 * <p>三条降级纪律: ① 密钥未配置 = {@link #available()} false, 打卡照常判定, 只是 faceSimilarity/
 * facePass 出 null; ② 外呼失败/回包无 Score = 记日志按「不比对」处理 (不加 FACE_MISMATCH,
 * 技术故障不能把人挡在门外); ③ 相似度为 0 也要如实落库 —— 0 分是结论, null 是没比。</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "oa.face.provider", havingValue = "tencent")
public class CheckinFaceTencentProvider extends AbstractCheckinFaceProvider {

    private final CheckinFaceProps faceProps;

    /** 单例长连客户端 (超时取打卡交互可接受上限, 不随调用变化) */
    private final RestClient rest;

    public CheckinFaceTencentProvider(OaProps props, CheckinFaceProps faceProps) {
        super(props);
        this.faceProps = faceProps;
        this.rest = RestClient.builder().requestFactory(factory(faceProps)).build();
    }

    /** 比对通道是否可用 (双密钥齐备) */
    @Override
    public boolean available() {
        return OaTexts.hasText(props.faceSecretId()) && OaTexts.hasText(props.faceSecretKey());
    }

    /** 1:1 比对: 两张图分别压好后的 JPEG 字节 → 相似度 (0.0000~1.0000); 未配置/失败 = empty */
    @Override
    public Optional<BigDecimal> compare(byte[] imageA, byte[] imageB) {
        if (!available()) {
            log.debug(CheckinConstants.LOG_FACE_DISABLED);
            return Optional.empty();
        }
        Map<String, String> body = new LinkedHashMap<>();
        body.put(CheckinFaceConstants.KEY_IMAGE_A, Base64.getEncoder().encodeToString(imageA));
        body.put(CheckinFaceConstants.KEY_IMAGE_B, Base64.getEncoder().encodeToString(imageB));
        return request(OaJsonb.write(body)).flatMap(this::score);
    }

    /** 静态活体不提供 (见类注释); 恒 empty = 活体段不参与判定 */
    @Override
    public Optional<Boolean> detectLiveness(byte[] candidate) {
        return Optional.empty();
    }

    private Optional<String> request(String payload) {
        String timestamp = String.valueOf(OaTime.now().atZone(OaTime.ZONE).toOffsetDateTime().toEpochSecond());
        Optional<String> authorization = CheckinTc3Utils.authorization(new CheckinTc3Utils.Signing(
                props.faceSecretId(), props.faceSecretKey(), payload, timestamp,
                URI.create(faceProps.tencentEndpoint()).getHost()));
        if (authorization.isEmpty()) {
            log.warn(CheckinFaceConstants.LOG_COMPARE_ERROR, CheckinFaceConstants.ALGORITHM, timestamp);
            return Optional.empty();
        }
        try {
            String body = rest.post()
                    .uri(faceProps.tencentEndpoint())
                    .header(CheckinFaceConstants.HEADER_AUTHORIZATION, authorization.get())
                    .header(CheckinFaceConstants.HEADER_ACTION, CheckinFaceConstants.ACTION)
                    .header(CheckinFaceConstants.HEADER_VERSION, CheckinFaceConstants.VERSION)
                    .header(CheckinFaceConstants.HEADER_TIMESTAMP, timestamp)
                    .headers(headers -> regionHeader(headers))
                    .contentType(MediaType.parseMediaType(CheckinFaceConstants.CONTENT_TYPE))
                    .body(payload)
                    .retrieve()
                    .body(String.class);
            return Optional.ofNullable(body);
        } catch (RuntimeException e) {
            log.warn(CheckinConstants.LOG_FACE_FAILED, e.getMessage());
            return Optional.empty();
        }
    }

    /** 区域可空 (比对产品不强制); 有值才送 X-TC-Region */
    private void regionHeader(HttpHeaders headers) {
        if (OaTexts.hasText(props.faceRegion())) {
            headers.set(CheckinFaceConstants.HEADER_REGION, props.faceRegion());
        }
    }

    /** 回包 Response.Score → 相似度; Error 节点/缺字段 = empty (不参与判定) */
    private Optional<BigDecimal> score(String body) {
        try {
            JsonNode response = OaJsonb.mapper().readTree(body).path(CheckinFaceConstants.NODE_RESPONSE);
            JsonNode error = response.path(CheckinFaceConstants.NODE_ERROR);
            if (!error.isMissingNode() && !error.isNull()) {
                log.warn(CheckinFaceConstants.LOG_COMPARE_ERROR,
                        error.path(CheckinFaceConstants.NODE_CODE).asText(),
                        error.path(CheckinFaceConstants.NODE_MESSAGE).asText());
                return Optional.empty();
            }
            JsonNode score = response.path(CheckinFaceConstants.NODE_SCORE);
            if (!score.isNumber()) {
                log.warn(CheckinFaceConstants.LOG_NO_SCORE, body);
                return Optional.empty();
            }
            return Optional.of(BigDecimal.valueOf(score.asDouble(0))
                    .divide(CheckinFaceConstants.SCORE_MAX, CheckinFaceConstants.SIMILARITY_SCALE,
                            RoundingMode.HALF_UP));
        } catch (Exception e) {
            log.warn(CheckinFaceConstants.LOG_COMPARE_FAILED, e.getMessage());
            return Optional.empty();
        }
    }

    private static SimpleClientHttpRequestFactory factory(CheckinFaceProps faceProps) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(faceProps.tencentConnectTimeoutMs());
        factory.setReadTimeout(faceProps.tencentReadTimeoutMs());
        return factory;
    }
}
