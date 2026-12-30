package com.jc.oa;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.util.AiKeyUtils;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AiKeyUtils 单测: 密钥形状/唯一性与 SHA-256 摘要口径 (计划档 §3.3 密钥形状)。
 */
class AiKeyUtilsTest {

    @Test
    void rawKeyMatchesShapeAndIsUnique() {
        String first = AiKeyUtils.newRawKey();
        String second = AiKeyUtils.newRawKey();
        assertThat(first).matches(AiConstants.RAW_KEY_SHAPE).hasSize(47);
        assertThat(second).matches(AiConstants.RAW_KEY_SHAPE).hasSize(47);
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void digestIsLowercaseSha256Hex() {
        assertThat(AiKeyUtils.digest("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
                .hasSize(64);
    }
}
