package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.system.SystemConstants;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * FX1 防时序枚举桩锚: DUMMY_PASSWORD_HASH 必须是合法 bcrypt 哈希 —— 格式坏掉时
 * BCryptPasswordEncoder 静默返回 false 且不做完整哈希运算, 时序同耗即失效。
 */
@Tag("data-safety")
public class AuthDummyHashTest {

    /** $2a/$2b/$2y + cost 两位 + 53 字符 salt+hash (BCrypt 口径) */
    private static final Pattern BCRYPT = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");

    @Test
    void dummyHashIsWellFormedBcryptAndRejectsGuess() {
        assertThat(BCRYPT.matcher(SystemConstants.DUMMY_PASSWORD_HASH).matches()).isTrue();
        assertThat(new BCryptPasswordEncoder().matches("timing-attack-probe-999",
                SystemConstants.DUMMY_PASSWORD_HASH)).isFalse();
    }
}
