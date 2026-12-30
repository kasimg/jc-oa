package com.jc.oa.permission;

import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.system.sysadmin.SysadminConstants;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * L22 supplier self 白名单的收窄链整合例 (纯函数, 手写 policy): 供应商会话走
 * {@code ScopeRules.selfNarrowed} 整段 —— 白名单键行内归属裁、白名单外整键不发。供应商会话判据以角色为准
 * ({@code RoleView.supplierSession}, 2026-11-07 从严刀): 供应商基线角色, 或 sid 解析得出 (门户会话 NO_ROLE
 * 无角色可判, base=employee, 靠 sid 认); 供应商角色但 sid 解析不出 = 身份链断, 全键整键不发。
 * 谓词级的格子在 {@code SupplierSelfScopeTest}, 真库腿在 {@code SupplierSelfNarrowIntegrationTest}。
 * (mask 层照走一格随 Map 链⑤⑥退役删除, FA2 末刀: 供应商行的字段级脱敏由 SupplierRowView
 * 的 @Masked 注解承载, 逐字节由 golden-face1 钉。)
 */
class BootstrapNarrowerSelfTest {

    @Test
    @DisplayName("self 白名单: sid 非空时白名单键行内归属裁, 白名单外整键不发")
    void supplierSidRunsTheSelfWhitelist() {
        BootstrapNarrower chain = chain("{\"suppliers\":{\"readRoles\":[\"*\"],\"denyBases\":[],"
                + "\"scope\":\"all\"},"
                + "\"coAccounts\":{\"readRoles\":[\"*\"],\"denyBases\":[],\"scope\":\"all\"}}");
        Map<String, Object> tables = Map.of(
                "suppliers", List.of(Map.of("id", "S-0007"), Map.of("id", "S-0012")),
                "coAccounts", List.of(Map.of("id", "COA1")));
        Map<String, Object> supplier = NarrowForTests.narrow(chain, tables, sidView("S-0007"));
        assertThat(ids(supplier, "suppliers")).containsExactly("S-0007");
        assertThat(supplier).doesNotContainKey("coAccounts");
    }

    @Test
    @DisplayName("判据以角色为准: 供应商基线 sid=null (身份链断) 全键整键不发; 门户 NO_ROLE 靠 sid 认; 非供应商基线不变")
    void supplierRoleWithoutSidFailsClosed() {
        BootstrapNarrower chain = chain("{\"suppliers\":{\"readRoles\":[\"*\"],\"denyBases\":[],\"scope\":\"all\"},"
                + "\"customers\":{\"readRoles\":[\"*\"],\"denyBases\":[],\"scope\":\"all\"},"
                + "\"messages\":{\"readRoles\":[\"*\"],\"denyBases\":[],\"scope\":\"serverFiltered\"},"
                + "\"DICT\":{\"readRoles\":[\"*\"],\"denyBases\":[],\"scope\":\"all\"}}");
        Map<String, Object> tables = Map.of(
                "suppliers", List.of(Map.of("id", "S-0007"), Map.of("id", "S-0012")),
                "customers", List.of(Map.of("id", "C1")),
                "messages", List.of(Map.of("id", "M1")),
                "DICT", List.of(Map.of("k", "status")));
        // 换格登记 (2026-11-07 从严刀): 角色是供应商但 sid 解析不出 —— 此前落内部视图, scope=all 键原样整键发
        // (本例旧名 nullSidRolesNeverEnterTheWhitelist, 旧断言 containsKey("suppliers")); 现无本档, 一键不发
        Map<String, Object> broken = NarrowForTests.narrow(chain, tables,
                new RoleView("supplier", "supplier", false, "self", List.of(), "供应商刘经理"));
        assertThat(broken).isEmpty();
        // 门户激活会话漏挂角色 (NO_ROLE: base 落 employee) 无角色可判, 仍靠 sid 认作供应商走白名单
        Map<String, Object> portal = NarrowForTests.narrow(chain, tables,
                new RoleView("", "employee", false, "self", List.of(), "", "S-0007"));
        assertThat(ids(portal, "suppliers")).containsExactly("S-0007");
        assertThat(portal).doesNotContainKey("customers").containsKeys("messages", "DICT");
        // 非供应商基线 sid=null: 判定不变 (内部视图照常)
        Map<String, Object> employee = NarrowForTests.narrow(chain, tables,
                new RoleView("employee", "employee", false, "mine", List.of(), "赵一凡"));
        assertThat(employee).containsKeys("suppliers", "customers", "messages", "DICT");
        // 判据锚与基线目录同值 (BASE_SUPPLIER 改名 / 基线目录改 code 即红)
        assertThat(SysadminConstants.BASES.stream().map(b -> b.code()).toList())
                .contains(PermissionConstants.BASE_SUPPLIER);
    }

    private static RoleView sidView(String sid) {
        return new RoleView("supplier", "supplier", false, "self", List.of(), "供应商刘经理", sid);
    }

    @SuppressWarnings("unchecked")
    private static List<String> ids(Map<String, Object> tables, String key) {
        return ((List<Map<String, Object>>) tables.get(key)).stream()
                .map(r -> String.valueOf(r.get("id"))).toList();
    }

    private static BootstrapNarrower chain(String readAcl) {
        return new BootstrapNarrower(new PermissionPolicy(
                "{\"readAcl\":" + readAcl + ",\"writeAcl\":{},"
                        + "\"moneyExempt\":[],"
                        + "\"moneyKeepByBase\":{\"pm\":[\"ap\"]},\"customerVisibleBases\":[\"business\"],"
                        + "\"projectScopeKeys\":[]}"));
    }
}
