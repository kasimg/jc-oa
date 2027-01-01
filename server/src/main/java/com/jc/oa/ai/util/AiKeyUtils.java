package com.jc.oa.ai.util;

import com.jc.oa.ai.AiConstants;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * AI 密钥生成与摘要工具 (唯一出口): oak_ + Base64Url 无填充 32 字节; 摘要 = 明文 SHA-256 小写十六进制。
 */
public final class AiKeyUtils {

    private static final int KEY_BYTES = 32;
    private static final String DIGEST_ALGO = "SHA-256";
    private static final HexFormat HEX = HexFormat.of();
    private static final SecureRandom RANDOM = new SecureRandom();

    private AiKeyUtils() {
    }

    /** 生成新明文密钥 (oak_ + 43 字符 Base64Url) */
    public static String newRawKey() {
        byte[] bytes = new byte[KEY_BYTES];
        RANDOM.nextBytes(bytes);
        return AiConstants.RAW_KEY_PREFIX
                + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 明文全文 SHA-256 小写十六进制 (64 位) */
    public static String digest(String rawKey) {
        return digestBytes(rawKey.getBytes(StandardCharsets.UTF_8));
    }

    /** 字节流 SHA-256 小写十六进制 (64 位; 导入文件幂等指纹) */
    public static String digestBytes(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance(DIGEST_ALGO);
            return HEX.formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
