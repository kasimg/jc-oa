package com.jc.oa.permission;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.WriteAclRules;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * writeAcl 键查找 (审计覆盖刀 2026-10-31): 精确优先、{var} 模板逐段、查无为 null ——
 * 写闸 fail-closed 与 OpLogAspect 入账都压在这一个判定上, 逐格钉死。
 */
class WriteAclRulesTest {

    private static final PermissionPolicy.WriteRule GATED = new PermissionPolicy.WriteRule(
            List.of("settle.apply"), List.of("admin"));
    private static final PermissionPolicy.WriteRule OPEN = new PermissionPolicy.WriteRule(
            List.of(), List.of("*"));

    private final WriteAclRules rules = new WriteAclRules(Map.of(
            "/api/settle/create", GATED,
            "/api/portal/entry/{token}", OPEN));

    @Test
    @DisplayName("精确键命中: path 原样, 格原样")
    void exactKeyWins() {
        WriteAclRules.Match match = rules.findMatch("/api/settle/create");
        assertThat(match.path()).isEqualTo("/api/settle/create");
        assertThat(match.rule()).isSameAs(GATED);
    }

    @Test
    @DisplayName("{var} 模板键按段匹配运行时 URI: path 返回模板键 (token 段不外泄), 格为模板键的格")
    void templateKeyMatchesBySegment() {
        WriteAclRules.Match match = rules.findMatch("/api/portal/entry/tok-9f3a");
        assertThat(match.path()).isEqualTo("/api/portal/entry/{token}");
        assertThat(match.rule()).isSameAs(OPEN);
    }

    @Test
    @DisplayName("模板段实值为空 / 段数不等 / 前缀不同 → 查无 (null)")
    void templateDoesNotOverMatch() {
        assertThat(rules.findMatch("/api/portal/entry/")).isNull();
        assertThat(rules.findMatch("/api/portal/entry/tok/extra")).isNull();
        assertThat(rules.findMatch("/api/portal/other/tok")).isNull();
    }

    @Test
    @DisplayName("未登记路径查无 (null) —— 写闸据此 403, 切面据此不入账")
    void unknownPathIsNull() {
        assertThat(rules.findMatch("/api/nope/action")).isNull();
    }
}
