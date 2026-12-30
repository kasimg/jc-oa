package com.jc.oa.hros.checkin;

import java.math.BigDecimal;
import java.util.Set;

/**
 * 人脸比对通道常量 (腾讯云人脸识别 CompareFace, TC3-HMAC-SHA256 签名;
 * 百度 V3: 在线图片活体 faceverify + 人脸对比 match)。
 * 密钥只走环境变量 (OaProps.faceSecretId/faceSecretKey、faceBaiduApiKey/faceBaiduSecretKey),
 * 本文件不含任何凭据; 未配置 = 对应通道静默禁用 (打卡照常判定, 只是没有人脸结论)。
 */
public final class CheckinFaceConstants {

    /** 人脸识别产品端点/签名 host 已迁 CheckinFaceProps (oa.face.*, 2026-11 配置化刀; host 由端点 URL 派生) */
    public static final String SERVICE = "faceid";
    public static final String ACTION = "CompareFace";
    public static final String VERSION = "2018-03-01";

    // ==== TC3 签名 (格式串单源; 拼接禁令红线 21e) ====
    public static final String ALGORITHM = "TC3-HMAC-SHA256";
    /** JDK 算法名 (验签用的 HMAC 与散列实现, 环境缺算法 = 降级不比对) */
    public static final String HMAC_ALGORITHM = "HmacSHA256";
    public static final String DIGEST_ALGORITHM = "SHA-256";
    public static final String CONTENT_TYPE = "application/json; charset=utf-8";
    public static final String SIGNED_HEADERS = "content-type;host";
    public static final String REQUEST_TERMINATOR = "tc3_request";
    public static final String SIGN_PREFIX = "TC3";
    /** 规范请求: 方法/路径/查询/头块/签名头/载荷散列 */
    public static final String CANONICAL_FORMAT = "POST\n/\n\ncontent-type:%s\nhost:%s\n\n%s\n%s";
    /** 待签串: 算法/时间戳/凭证范围/规范请求散列 */
    public static final String STRING_TO_SIGN_FORMAT = "%s\n%s\n%s\n%s";
    /** 凭证范围: 日期/服务/终止符 */
    public static final String CREDENTIAL_SCOPE_FORMAT = "%s/%s/%s";
    /** Authorization 头 */
    public static final String AUTH_FORMAT = "%s Credential=%s/%s, SignedHeaders=%s, Signature=%s";

    // ==== 请求头/报文键 ====
    public static final String HEADER_AUTHORIZATION = "Authorization";
    public static final String HEADER_ACTION = "X-TC-Action";
    public static final String HEADER_VERSION = "X-TC-Version";
    public static final String HEADER_TIMESTAMP = "X-TC-Timestamp";
    public static final String HEADER_REGION = "X-TC-Region";
    public static final String KEY_IMAGE_A = "ImageA";
    public static final String KEY_IMAGE_B = "ImageB";

    /** 回包节点: Response.Score (0~100) / Response.Error.Code|Message */
    public static final String NODE_RESPONSE = "Response";
    public static final String NODE_SCORE = "Score";
    public static final String NODE_ERROR = "Error";
    public static final String NODE_CODE = "Code";
    public static final String NODE_MESSAGE = "Message";

    /** 相似度换算 (Score 0~100 → 0.0000~1.0000 落 numeric(5,4)) */
    public static final BigDecimal SCORE_MAX = new BigDecimal("100");
    public static final int SIMILARITY_SCALE = 4;

    /** 外呼超时已迁 CheckinFaceProps (oa.face.tencent-connect/read-timeout-ms) */

    // ==== 日志 ====
    public static final String LOG_COMPARE_FAILED = "人脸比对回包异常 (不参与判定): {}";
    public static final String LOG_COMPARE_ERROR = "人脸比对失败 {}: {}";
    public static final String LOG_NO_SCORE = "人脸比对回包无 Score 字段 (不参与判定): {}";

    // ==== 百度 V3 通道 (在线图片活体 + 人脸对比, oa.face.provider=baidu) ====
    public static final String BAIDU_TOKEN_URL = "https://aip.baidubce.com/oauth/2.0/token";
    public static final String BAIDU_MATCH_URL = "https://aip.baidubce.com/rest/2.0/face/v3/match";
    public static final String BAIDU_FACEVERIFY_URL =
            "https://aip.baidubce.com/rest/2.0/face/v3/faceverify";
    public static final String BAIDU_TOKEN_URL_FORMAT =
            BAIDU_TOKEN_URL + "?grant_type=client_credentials&client_id=%s&client_secret=%s";
    /** 业务接口 URL 拼接 (拼接禁令红线 21e: 模板进常量) */
    public static final String BAIDU_API_URL_FORMAT = "%s?access_token=%s";
    /** token 提前 1 小时视为过期, 避免边界上拿到失效 token */
    public static final long BAIDU_TOKEN_REFRESH_AHEAD_MS = 3600_000L;
    /** expires_in 缺字段时的兜底有效期 (秒, 保守 1 天; 百度正常回 30 天) */
    public static final long BAIDU_TOKEN_DEFAULT_TTL_SEC = 86_400L;
    /** token 失效码 (100 无效 / 110 失效 / 111 过期) → 刷新重试一次 */
    public static final Set<Integer> BAIDU_TOKEN_RETRY_CODES = Set.of(100, 110, 111);
    public static final String BAIDU_KEY_IMAGE = "image";
    public static final String BAIDU_KEY_IMAGE_TYPE = "image_type";
    public static final String BAIDU_KEY_FACE_TYPE = "face_type";
    public static final String BAIDU_KEY_QUALITY = "quality_control";
    public static final String BAIDU_KEY_FACE_FIELD = "face_field";
    public static final String BAIDU_KEY_OPTION = "option";
    public static final String BAIDU_IMAGE_TYPE = "BASE64";
    public static final String BAIDU_FACE_TYPE = "LIVE";
    public static final String BAIDU_QUALITY_CONTROL = "NORMAL";
    public static final String BAIDU_FACE_FIELD = "spoofing";
    public static final String BAIDU_OPTION = "COMMON";
    /** 活体/合成图阈值已迁 CheckinFaceProps (oa.face.baidu-live/spoof-threshold; 0.9 档 6/6 拦翻拍) */
    // 回包节点
    public static final String BAIDU_NODE_RESULT = "result";
    public static final String BAIDU_NODE_ERROR_CODE = "error_code";
    public static final String BAIDU_NODE_ERROR_MSG = "error_msg";
    public static final String BAIDU_NODE_SCORE = "score";
    public static final String BAIDU_NODE_FACE_LIVENESS = "face_liveness";
    public static final String BAIDU_NODE_FACE_LIST = "face_list";
    public static final String BAIDU_NODE_SPOOFING = "spoofing";
    public static final String BAIDU_NODE_ACCESS_TOKEN = "access_token";
    public static final String BAIDU_NODE_EXPIRES_IN = "expires_in";
    // 日志
    public static final String LOG_BAIDU_API_ERROR = "百度人脸接口报错 {} (本次不参与判定): {}";
    public static final String LOG_BAIDU_TOKEN_FAILED = "百度 access_token 获取失败, 本次不参与判定: {}";
    public static final String LOG_BAIDU_NO_SCORE = "百度比对回包无 score 字段 (不参与判定): {}";
    public static final String LOG_BAIDU_NO_LIVENESS = "百度活体回包无 face_liveness 字段 (不参与判定): {}";

    private CheckinFaceConstants() {
    }
}
