package com.jc.oa.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * oa.* 配置单点: 自有配置与框架值、环境密钥全走这里绑定, 项目零 {@code @Value}。
 */
@ConfigurationProperties(prefix = "oa")
public record OaProps(

        /** 供应商门户落地页 origin (邀约 url 前缀; dev 5175 紧跟主站) */
        @DefaultValue("http://localhost:5175") String portalOrigin,

        /** 附件根目录 */
        @DefaultValue("./uploads") String uploadDir,

        /** springdoc 契约标题 */
        @DefaultValue("oa-copy-server API") String apiTitle,

        /** springdoc 契约版本 */
        @DefaultValue("v1") String apiVersion,

        /** springdoc 契约描述 */
        @DefaultValue("嘉创 OA 自研系统 — envelope 统一响应, 业务接口 HTTP 恒 200") String apiDescription,

        /** 初始管理员口令 (环境密钥, 经 yml 占位 ${ADMIN_INIT_PASSWORD:} 注入; 空则启动时随机生成) */
        @DefaultValue("") String adminInitPassword,

        /** 后端端口 (经 yml 占位绑 ${server.port:8083}; 仅诊断回显用, 前端不消费) */
        @DefaultValue("8083") int apiPort,

        /** 应用名 (经 yml 占位绑 ${spring.application.name}; 探针回显用) */
        @DefaultValue("oa-copy-server") String appName,

        /** push 渠道: uniCloud unipush-relay 中继 URL (空 = 渠道静默禁用) */
        @DefaultValue("") String pushRelayUrl,

        /** push 渠道: 中继鉴权 secret (环境密钥, ≥32 位; 与云函数环境变量同值) */
        @DefaultValue("") String pushRelaySecret,

        /** 打卡人脸通道: mock (默认, 相似度/活体恒通过链路点亮) / tencent (真比对, 密钥另配) */
        @DefaultValue("mock") String faceProvider,

        /** 打卡人脸比对: 腾讯云 secretId (环境密钥, 不进库不进码; 空 = 比对静默禁用, 打卡照常) */
        @DefaultValue("") String faceSecretId,

        /** 打卡人脸比对: 腾讯云 secretKey (同上门禁口径) */
        @DefaultValue("") String faceSecretKey,

        /** 打卡人脸比对: 区域 (可选; 空 = 不送 X-TC-Region 头) */
        @DefaultValue("") String faceRegion,

        /** 打卡人脸通道 (百度 V3 活体+比对): API Key (环境密钥, 不进库不进码; 空 = baidu 通道静默禁用) */
        @DefaultValue("") String faceBaiduApiKey,

        /** 打卡人脸通道 (百度 V3): Secret Key (同上门禁口径) */
        @DefaultValue("") String faceBaiduSecretKey,

        /** 打卡人脸比对: 通过阈值 (云端 Score 0~100, 达到即 pass) */
        @DefaultValue("70") int faceThreshold,

        /** 通用图片识别提取: 智谱 GLM API key (环境密钥, 不进库不进码; 空 = 识别关闭, 调用折 OCR-0001) */
        @DefaultValue("") String glmApiKey,

        /** 通用图片识别提取: 多模态视觉模型名 (换模型只改环境变量, 不动代码) */
        @DefaultValue("glm-5.3-flash") String glmModel,

        /** 通用图片识别提取: chat/completions 完整地址 (默认智谱开放平台公网) */
        @DefaultValue("https://open.bigmodel.cn/api/paas/v4/chat/completions") String glmEndpoint,

        /** BCrypt 哈希强度 (默认 10; 仅集成测试覆写为 4 提速, 生产保持 10) */
        @DefaultValue("10") int bcryptStrength) {
}
