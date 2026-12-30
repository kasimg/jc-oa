package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.security.LoginPrincipal;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 门户激活 500 根修回归 (2026-10-20 S-0007): LoginPrincipal 实现 Principal 后,
 * authentication.getName() 返 username 而非 record toString() 全串 ——
 * spring_session.principal_name varchar(100) 不再被长昵称撑爆 (雷A 会话爆列)。
 */
@Tag("data-safety")
class LoginPrincipalTest {

    @Test
    void getNameReturnsUsernameNotToString() {
        // 昵称取雷A 真实形状 (马尼拉 BPO Data Services Inc.)
        LoginPrincipal principal = new LoginPrincipal(12L, "s0007",
                "马尼拉 BPO Data Services Inc.", false);
        assertThat(principal.getName()).as("getName() 返 username, 落 principal_name 列恒为短账号名")
                .isEqualTo("s0007");
        // 对照: 未根修时 getName() 退化为 toString(), 该串超 100 字符爆 varchar(100) 列
        assertThat(principal.toString().length()).isGreaterThan(100);
    }
}
