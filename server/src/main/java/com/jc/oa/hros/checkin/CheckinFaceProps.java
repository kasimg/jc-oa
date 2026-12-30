package com.jc.oa.hros.checkin;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 人脸比对通道调优参数 (oa.face.* 嵌套块; 与 OaProps 的 oa.face-* 平铺密钥键共存, 键路径不同)。
 * 改配置重启生效; 台账 server/docs/业务参数配置.md。密钥仍只走 OaProps 环境变量, 本类不含凭据。
 */
@Validated
@ConfigurationProperties(prefix = "oa.face")
public record CheckinFaceProps(

        /** 腾讯云人脸识别产品端点 (TC3 签名 host 由该 URL 派生) */
        @DefaultValue("https://faceid.tencentcloudapi.com") String tencentEndpoint,

        /** 腾讯外呼连接超时 (毫秒; 打卡是当面等结果的交互) */
        @DefaultValue("3000") @Min(100) int tencentConnectTimeoutMs,

        /** 腾讯外呼读超时 (毫秒) */
        @DefaultValue("8000") @Min(100) int tencentReadTimeoutMs,

        /** 百度活体 HIGH 档阈值 (face_liveness ≥ 该值过; 官方误拒率 1%/攻击拒绝 99.77%) */
        @DefaultValue("0.9") @DecimalMin("0") BigDecimal baiduLiveThreshold,

        /** 百度合成图判定阈值 (spoofing > 该值视为合成图攻击; 官方推荐档) */
        @DefaultValue("0.00048") @DecimalMin("0") BigDecimal baiduSpoofThreshold) {
}
