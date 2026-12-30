package com.jc.oa.hros.checkin.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.CheckinFaceConstants;
import com.jc.oa.hros.checkin.CheckinFaceProps;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 百度 V3 人脸通道 (oa.face.provider=baidu): 1:1 比对接人脸对比 match、静态活体接
 * 在线图片活体 faceverify。活体 HIGH 档阈值 0.9 + 合成图阈值 0.00048
 * (2026-10-30 试用实测: 0.3 推荐档对屏幕翻拍漏检一半, 0.9 档 6/6 全拦, 误拒率 1% 靠重拍兜底)。
 *
 * <p>降级契约同腾讯通道: ① 双密钥未配置 = {@link #available()} false, 人脸/活体段整体
 * 跳过; ② 外呼失败/回包报错 = 记日志按「不参与判定」处理 (技术故障不把人挡在门外);
 * ③ 活体分低于阈值是如实结论 (false → LIVENESS_FAIL 拒绝), 不是故障。
 * access_token 内存缓存, 过期前 1 小时自动重取, 失效码 (100/110/111) 重试一次。</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "oa.face.provider", havingValue = "baidu")
public class CheckinFaceBaiduProvider extends AbstractCheckinFaceProvider {

    /** 单例长连客户端 (超时同腾讯通道, 打卡是用户当面等结果的交互) */
    private final RestClient rest;

    private final CheckinFaceProps faceProps;
    private final Object tokenLock = new Object();
    private String token;
    private long tokenExpireAtMs;

    public CheckinFaceBaiduProvider(OaProps props, CheckinFaceProps faceProps) {
        super(props);
        this.faceProps = faceProps;
        this.rest = RestClient.builder().requestFactory(factory(faceProps)).build();
    }

    /** 比对通道是否可用 (双密钥齐备) */
    @Override
    public boolean available() {
        return OaTexts.hasText(props.faceBaiduApiKey())
                && OaTexts.hasText(props.faceBaiduSecretKey());
    }

    /** 1:1 比对: 底片与现场照 (比对规格件 JPEG) → 相似度 (0.0000~1.0000); 失败 = empty */
    @Override
    public Optional<BigDecimal> compare(byte[] baseline, byte[] candidate) {
        if (!available()) {
            log.debug(CheckinConstants.LOG_FACE_DISABLED);
            return Optional.empty();
        }
        List<Map<String, String>> payload = List.of(imageEntry(baseline), imageEntry(candidate));
        return call(CheckinFaceConstants.BAIDU_MATCH_URL, payload)
                .flatMap(this::similarity);
    }

    /** 静态活体: HIGH 档阈值 + 合成图阈值; false 是如实结论 (挡人), 失败 = empty */
    @Override
    public Optional<Boolean> detectLiveness(byte[] candidate) {
        Map<String, String> entry = imageEntry(candidate);
        entry.put(CheckinFaceConstants.BAIDU_KEY_FACE_FIELD,
                CheckinFaceConstants.BAIDU_FACE_FIELD);
        entry.put(CheckinFaceConstants.BAIDU_KEY_OPTION, CheckinFaceConstants.BAIDU_OPTION);
        return call(CheckinFaceConstants.BAIDU_FACEVERIFY_URL, List.of(entry))
                .flatMap(this::livenessVerdict);
    }

    /** 回包 result.score (0~100) → 相似度 0.0000~1.0000 落库口径 */
    Optional<BigDecimal> similarity(JsonNode result) {
        JsonNode score = result.path(CheckinFaceConstants.BAIDU_NODE_SCORE);
        if (!score.isNumber()) {
            log.warn(CheckinFaceConstants.LOG_BAIDU_NO_SCORE, result);
            return Optional.empty();
        }
        return Optional.of(BigDecimal.valueOf(score.asDouble(0))
                .divide(CheckinFaceConstants.SCORE_MAX, CheckinFaceConstants.SIMILARITY_SCALE,
                        RoundingMode.HALF_UP));
    }

    /** 活体裁决: face_liveness ≥ 0.9 且 face_list[0].spoofing < 0.00048 才算真人现场 */
    Optional<Boolean> livenessVerdict(JsonNode result) {
        JsonNode score = result.path(CheckinFaceConstants.BAIDU_NODE_FACE_LIVENESS);
        if (!score.isNumber()) {
            log.warn(CheckinFaceConstants.LOG_BAIDU_NO_LIVENESS, result);
            return Optional.empty();
        }
        JsonNode spoof = result.path(CheckinFaceConstants.BAIDU_NODE_FACE_LIST).path(0)
                .path(CheckinFaceConstants.BAIDU_NODE_SPOOFING);
        boolean live = BigDecimal.valueOf(score.asDouble(0))
                .compareTo(faceProps.baiduLiveThreshold()) >= 0
                && (!spoof.isNumber() || BigDecimal.valueOf(spoof.asDouble(0))
                        .compareTo(faceProps.baiduSpoofThreshold()) < 0);
        return Optional.of(live);
    }

    /** 外呼 + 报错处理: token 失效码刷新重试一次, 其余报错 = empty (不参与判定) */
    private Optional<JsonNode> call(String url, Object payload) {
        String body = post(url, payload);
        JsonNode root = parse(body);
        if (root == null) {
            return Optional.empty();
        }
        int code = root.path(CheckinFaceConstants.BAIDU_NODE_ERROR_CODE).asInt(0);
        if (CheckinFaceConstants.BAIDU_TOKEN_RETRY_CODES.contains(code)) {
            accessToken(true);
            body = post(url, payload);
            root = parse(body);
            if (root == null) {
                return Optional.empty();
            }
            code = root.path(CheckinFaceConstants.BAIDU_NODE_ERROR_CODE).asInt(0);
        }
        if (code != 0) {
            log.warn(CheckinFaceConstants.LOG_BAIDU_API_ERROR, code,
                    root.path(CheckinFaceConstants.BAIDU_NODE_ERROR_MSG).asText());
            return Optional.empty();
        }
        return Optional.of(root.path(CheckinFaceConstants.BAIDU_NODE_RESULT));
    }

    /** POST JSON 业务接口; 传输层失败 = null (调用方按「不参与判定」降级) */
    private String post(String url, Object payload) {
        String tokenValue = accessToken(false);
        if (tokenValue == null) {
            return null;
        }
        try {
            return rest.post()
                    .uri(String.format(CheckinFaceConstants.BAIDU_API_URL_FORMAT, url, tokenValue))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(OaJsonb.write(payload))
                    .retrieve()
                    .body(String.class);
        } catch (RuntimeException e) {
            log.warn(CheckinConstants.LOG_FACE_FAILED, e.getMessage());
            return null;
        }
    }

    /** access_token (缓存 + 失效重取); 取不到 = null, 调用方按不参与判定降级 */
    private String accessToken(boolean forceRefresh) {
        synchronized (tokenLock) {
            if (!forceRefresh && token != null
                    && System.currentTimeMillis() < tokenExpireAtMs) {
                return token;
            }
            try {
                String body = rest.get()
                        .uri(String.format(CheckinFaceConstants.BAIDU_TOKEN_URL_FORMAT,
                                props.faceBaiduApiKey(), props.faceBaiduSecretKey()))
                        .retrieve()
                        .body(String.class);
                JsonNode root = OaJsonb.readOrNull(body, JsonNode.class);
                String fresh = root == null ? null
                        : root.path(CheckinFaceConstants.BAIDU_NODE_ACCESS_TOKEN).asText(null);
                if (!OaTexts.hasText(fresh)) {
                    log.warn(CheckinFaceConstants.LOG_BAIDU_TOKEN_FAILED, body);
                    return null;
                }
                token = fresh;
                tokenExpireAtMs = System.currentTimeMillis()
                        + root.path(CheckinFaceConstants.BAIDU_NODE_EXPIRES_IN)
                        .asLong(CheckinFaceConstants.BAIDU_TOKEN_DEFAULT_TTL_SEC) * 1000L
                        - CheckinFaceConstants.BAIDU_TOKEN_REFRESH_AHEAD_MS;
                return token;
            } catch (RuntimeException e) {
                log.warn(CheckinFaceConstants.LOG_BAIDU_TOKEN_FAILED, e.getMessage());
                return null;
            }
        }
    }

    private JsonNode parse(String body) {
        JsonNode root = body == null ? null : OaJsonb.readOrNull(body, JsonNode.class);
        if (root == null) {
            log.warn(CheckinConstants.LOG_FACE_FAILED, body);
        }
        return root;
    }

    /** 比对规格件 → 请求体条目 (BASE64 + LIVE + 质量控制 NORMAL) */
    private Map<String, String> imageEntry(byte[] image) {
        Map<String, String> entry = new LinkedHashMap<>();
        entry.put(CheckinFaceConstants.BAIDU_KEY_IMAGE,
                Base64.getEncoder().encodeToString(image));
        entry.put(CheckinFaceConstants.BAIDU_KEY_IMAGE_TYPE,
                CheckinFaceConstants.BAIDU_IMAGE_TYPE);
        entry.put(CheckinFaceConstants.BAIDU_KEY_FACE_TYPE,
                CheckinFaceConstants.BAIDU_FACE_TYPE);
        entry.put(CheckinFaceConstants.BAIDU_KEY_QUALITY,
                CheckinFaceConstants.BAIDU_QUALITY_CONTROL);
        return entry;
    }

    private static SimpleClientHttpRequestFactory factory(CheckinFaceProps faceProps) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(faceProps.tencentConnectTimeoutMs());
        factory.setReadTimeout(faceProps.tencentReadTimeoutMs());
        return factory;
    }
}
