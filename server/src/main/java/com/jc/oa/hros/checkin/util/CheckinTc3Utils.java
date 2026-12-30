package com.jc.oa.hros.checkin.util;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.checkin.CheckinFaceConstants;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 腾讯云 TC3-HMAC-SHA256 签名 (照官方签名流程逐步落地, 只服务 CompareFace 一种调用形状)。
 * 秘钥只以入参形式流经本类, 不落日志不落盘; 算法/编码失败 (JDK 缺算法属环境级故障) 返回 empty,
 * 由调用方降级为「本次不比对」—— 比对是加料, 不是打卡的必经闸。
 */
public final class CheckinTc3Utils {

    /** 签名入参 (secretId/secretKey 来自环境变量, payload = 与实际发送逐字节一致的 JSON;
     *  host 由可配置端点 URL 派生, service 仍协议常量) */
    public record Signing(String secretId, String secretKey, String payload, String timestamp,
            String host) {
    }

    private static final int HEX_RADIX_SHIFT = 4;
    private static final int BYTE_MASK = 0xFF;

    private CheckinTc3Utils() {
    }

    /** 组装 Authorization 头; 任一步失败 = empty */
    public static Optional<String> authorization(Signing in) {
        String date = utcDate(in.timestamp());
        String scope = String.format(CheckinFaceConstants.CREDENTIAL_SCOPE_FORMAT, date,
                CheckinFaceConstants.SERVICE, CheckinFaceConstants.REQUEST_TERMINATOR);
        String canonical = String.format(CheckinFaceConstants.CANONICAL_FORMAT,
                CheckinFaceConstants.CONTENT_TYPE, in.host(),
                CheckinFaceConstants.SIGNED_HEADERS, sha256Hex(in.payload()));
        String stringToSign = String.format(CheckinFaceConstants.STRING_TO_SIGN_FORMAT,
                CheckinFaceConstants.ALGORITHM, in.timestamp(), scope, sha256Hex(canonical));
        Optional<byte[]> secretDate = hmac(CheckinFaceConstants.SIGN_PREFIX + in.secretKey(), date);
        Optional<byte[]> secretService = secretDate.flatMap(k -> hmac(k, CheckinFaceConstants.SERVICE));
        Optional<byte[]> secretSigning = secretService
                .flatMap(k -> hmac(k, CheckinFaceConstants.REQUEST_TERMINATOR));
        Optional<String> signature = secretSigning.flatMap(k -> hmacHex(k, stringToSign));
        return signature.map(s -> String.format(CheckinFaceConstants.AUTH_FORMAT,
                CheckinFaceConstants.ALGORITHM, in.secretId(), scope,
                CheckinFaceConstants.SIGNED_HEADERS, s));
    }

    /** 时间戳 (秒) → 签名用 UTC 日期 */
    public static String utcDate(String epochSeconds) {
        return Instant.ofEpochSecond(Long.parseLong(epochSeconds))
                .atOffset(ZoneOffset.UTC).format(OaTime.DATE);
    }

    /** 字符串散列 (十六进制小写); 环境缺算法时出空串 → 云端回签名错, 调用方降级不比对 */
    public static String sha256Hex(String data) {
        try {
            MessageDigest digest = MessageDigest.getInstance(CheckinFaceConstants.DIGEST_ALGORITHM);
            return hex(digest.digest(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { // swallow-ok: TC3 签名工具本体, 环境缺摘要算法降级空串, 云端回签名错调用方折不比对
            return OaConstants.EMPTY;
        }
    }

    private static Optional<byte[]> hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance(CheckinFaceConstants.HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key, CheckinFaceConstants.HMAC_ALGORITHM));
            return Optional.of(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { // swallow-ok: TC3 签名工具本体, 环境缺 HMAC 算法降级 empty, 调用方折「本次不比对」
            return Optional.empty();
        }
    }

    private static Optional<byte[]> hmac(String key, String data) {
        return hmac(key.getBytes(StandardCharsets.UTF_8), data);
    }

    /** 带密钥 HmacSHA256 → 十六进制签名串 */
    private static Optional<String> hmacHex(byte[] key, String data) {
        return hmac(key, data).map(CheckinTc3Utils::hex);
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> HEX_RADIX_SHIFT) & 0x0F, 16));
            sb.append(Character.forDigit(b & BYTE_MASK, 16));
        }
        return sb.toString();
    }
}
