package com.jc.oa.ocr.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.ocr.OcrConstants;
import com.jc.oa.ocr.OcrErrorCode;
import com.jc.oa.ocr.OcrProps;
import com.jc.oa.ocr.dto.GlmExtractResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * 智谱 GLM 多模态视觉通道 (open.bigmodel.cn chat/completions, Bearer 鉴权):
 * 一张 JPEG (data URL 内联) + 一段识图提示词 → 模型回的单层 JSON → 字段 Map。
 * 两条纪律: ① key 未配置 = enabled() false, 上层折 OCR-0001 **明确报错** (识别是用户主动动作,
 * 不照打卡人脸那套静默降级, 人得知道为什么按钮没反应); ② 外呼失败 / 回包解析失败 = 记日志折
 * OCR-0003, 不裸抛 500、不外泄上游细节。
 */
@Slf4j
@Service
public class GlmVisionService {

    private final OaProps props;
    private final OcrProps ocrProps;

    /** 单例长连客户端 (超时取交互可接受上限, 不随调用变化) */
    private final RestClient rest;

    public GlmVisionService(OaProps props, OcrProps ocrProps) {
        this.props = props;
        this.ocrProps = ocrProps;
        this.rest = RestClient.builder().requestFactory(factory(ocrProps)).build();
    }

    /** 通道是否可用 (key 已配) */
    public boolean enabled() {
        return OaTexts.hasText(props.glmApiKey());
    }

    /** 一张 JPEG + 提示词 → 字段回包; 未配置折 OCR-0001, 外呼/解析失败折 OCR-0003 */
    public GlmExtractResult extract(byte[] jpeg, String guide) {
        Map<String, Object> image = new LinkedHashMap<>();
        image.put(OcrConstants.KEY_TYPE, OcrConstants.TYPE_IMAGE_URL);
        image.put(OcrConstants.KEY_IMAGE_URL, Map.of(OcrConstants.KEY_URL,
                OcrConstants.DATA_URL_PREFIX + Base64.getEncoder().encodeToString(jpeg)));
        Map<String, Object> text = new LinkedHashMap<>();
        text.put(OcrConstants.KEY_TYPE, OcrConstants.TYPE_TEXT);
        text.put(OcrConstants.KEY_TEXT, guide);
        Map<String, Object> message = new LinkedHashMap<>();
        message.put(OcrConstants.KEY_ROLE, OcrConstants.ROLE_USER);
        message.put(OcrConstants.KEY_CONTENT, List.of(image, text));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(OcrConstants.KEY_MODEL, props.glmModel());
        body.put(OcrConstants.KEY_MESSAGES, List.of(message));
        String resp;
        try {
            resp = rest.post()
                    .uri(props.glmEndpoint())
                    .header(OcrConstants.HEADER_AUTHORIZATION, OcrConstants.BEARER_PREFIX + props.glmApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(OaJsonb.write(body))
                    .retrieve()
                    .body(String.class);
        } catch (RuntimeException e) {
            log.warn(OcrConstants.LOG_UPSTREAM_FAILED, e.getMessage());
            throw OcrErrorCode.UPSTREAM.of();
        }
        return parseContent(resp);
    }

    /** 回包 choices[0].message.content → 剥围栏/抠大括号 → 单层 JSON → 字段回包 (值统一字符串) */
    private GlmExtractResult parseContent(String resp) {
        try {
            String content = OaJsonb.mapper().readTree(resp)
                    .path(OcrConstants.NODE_CHOICES).path(0)
                    .path(OcrConstants.NODE_MESSAGE).path(OcrConstants.NODE_CONTENT).asText();
            String json = stripFence(content);
            Map<String, String> out = new LinkedHashMap<>();
            OaJsonb.mapper().readTree(json).fields().forEachRemaining(
                    e -> out.put(e.getKey(), e.getValue().asText()));
            return new GlmExtractResult(out);
        } catch (JsonProcessingException e) {
            log.warn(OcrConstants.LOG_PARSE_FAILED, e.getMessage());
            throw OcrErrorCode.UPSTREAM.of();
        }
    }

    /** 模型偶尔裹 ```json 围栏或多说一句话: 抠首 { 到尾 } 兜住, 抠不到原样交 (解析失败折 OCR-0003) */
    private static String stripFence(String content) {
        String text = OaTexts.trim(content);
        int head = text.indexOf(OcrConstants.BRACE_OPEN);
        int tail = text.lastIndexOf(OcrConstants.BRACE_CLOSE);
        return head >= 0 && tail > head ? text.substring(head, tail + 1) : text;
    }

    private static SimpleClientHttpRequestFactory factory(OcrProps ocrProps) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(ocrProps.connectTimeoutMs());
        factory.setReadTimeout(ocrProps.readTimeoutMs());
        return factory;
    }
}
