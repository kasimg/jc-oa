package com.jc.oa.permission;

import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.assertj.core.api.InstanceOfAssertFactories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 收窄链的层语义单测 (设计稿 §4.1 / ADR 0027):
 * 退役 scope=mine 与角色级行裁后，保留 ① readRoles ② denyBases ⑦ serverFiltered 及 supplier self 白名单。
 *
 * <p>纯函数级: 不起 Spring、不连库。</p>
 */
class BootstrapNarrowerTest {

    @Test
    @DisplayName("① readRoles 白名单: 名单外的基线整键不发 (不是发空数组)")
    void readRolesGate() {
        BootstrapNarrower chain = chain("{\"projects\":{\"readRoles\":[\"finance\"],\"denyBases\":[],"
                + "\"scope\":\"all\"}}");
        Map<String, Object> tables = Map.of("projects", List.of(Map.of("id", "P1")));
        assertThat(NarrowForTests.narrow(chain, tables, role("finance", true))).containsKey("projects");
        assertThat(NarrowForTests.narrow(chain, tables, role("pm", false))).isEmpty();
        assertThat(NarrowForTests.narrow(chain, tables, role("admin", true))).isEmpty();
    }

    @Test
    @DisplayName("② denyBases 在名单之上再减一层")
    void denyBasesGate() {
        BootstrapNarrower chain = chain("{\"customers\":{\"readRoles\":[\"*\"],"
                + "\"denyBases\":[\"employee\"],\"scope\":\"all\"}}");
        Map<String, Object> tables = Map.of("customers", List.of(Map.of("id", "C1")));
        assertThat(NarrowForTests.narrow(chain, tables, role("employee", false))).isEmpty();
        assertThat(NarrowForTests.narrow(chain, tables, role("business", true))).containsKey("customers");
    }

    @Test
    @DisplayName("⑦ serverFiltered 的键跳过行裁: 该域已在自己域内过滤完, 链上原样透传")
    void serverFilteredSkipsRestOfChain() {
        BootstrapNarrower chain = chain("{\"messages\":{\"readRoles\":[\"*\"],\"denyBases\":[],"
                + "\"scope\":\"serverFiltered\"}}");
        Map<String, Object> tables = Map.of("messages", List.of(Map.of("id", "M1", "amount", "9")));
        assertThat(row(NarrowForTests.narrow(chain, tables, role("employee", false)), "messages"))
                .containsEntry("amount", "9");
    }

    @Test
    @DisplayName("ADR 0027: policy 若仍声明 self 或已退役的 mine → 启动即失败")
    void unimplementedScopeFailsFast() {
        PermissionPolicy selfScope = policy("{\"suppliers\":{\"readRoles\":[\"*\"],\"denyBases\":[],"
                + "\"scope\":\"self\"}}", "[]");
        assertThatThrownBy(() -> new BootstrapNarrower(selfScope))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("suppliers → scope=self");
        PermissionPolicy mineScope = policy("{\"suppliers\":{\"readRoles\":[\"*\"],\"denyBases\":[],"
                + "\"scope\":\"mine\"}}", "[]");
        assertThatThrownBy(() -> new BootstrapNarrower(mineScope))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("suppliers → scope=mine");
    }

    @Test
    @DisplayName("内部角色在 serverFiltered/all 键下原样透传，不按角色级 scope 暗裁")
    void internalRolePassesThroughWithoutRoleScope() {
        BootstrapNarrower chain = chain("{\"projects\":{\"readRoles\":[\"*\"],\"denyBases\":[],"
                + "\"scope\":\"serverFiltered\"}}");
        Map<String, Object> tables = Map.of("projects", List.of(
                Map.of("id", "P1", "pm", "赵一凡", "members", List.of("赵一凡")),
                Map.of("id", "P2", "pm", "沈枭雄", "members", List.of("孙晓"))));
        Map<String, Object> pm = NarrowForTests.narrow(chain, tables, view("pm", false, "serverFiltered", "赵一凡"));
        assertThat(pm.get("projects")).isSameAs(tables.get("projects"));
    }

    @Test
    @DisplayName("供应商会话 (sid 解析得出) 仍走 self 白名单按归属裁行")
    void supplierSessionUsesSelfWhitelist() {
        BootstrapNarrower chain = chain("{\"projects\":{\"readRoles\":[\"*\"],\"denyBases\":[],"
                + "\"scope\":\"serverFiltered\"}}");
        Map<String, Object> tables = Map.of(
                "projects", List.of(Map.of("id", "P1", "pm", "赵一凡", "members", List.of("赵一凡"))));
        assertThat(NarrowForTests.narrow(chain, tables,
                new RoleView("", "employee", false, "self", List.of(), "", "S-0001")).get("projects"))
                .asInstanceOf(InstanceOfAssertFactories.list(Object.class))
                .isEmpty();
    }

    private static BootstrapNarrower chain(String readAcl) {
        return new BootstrapNarrower(policy(readAcl, "[]"));
    }

    private static PermissionPolicy policy(String readAcl, String exempt) {
        return new PermissionPolicy("{\"readAcl\":" + readAcl + ",\"writeAcl\":{},"
                + "\"moneyExempt\":" + exempt + ",\"projectScopeKeys\":[]}");
    }

    private static RoleView role(String base, boolean money) {
        return view(base, money, "serverFiltered", base + "操作员");
    }

    private static RoleView view(String base, boolean money, String scope, String nickname) {
        return new RoleView(base, base, money, scope, List.of(), nickname);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> row(Map<String, Object> tables, String key) {
        return ((List<Map<String, Object>>) tables.get(key)).get(0);
    }
}
