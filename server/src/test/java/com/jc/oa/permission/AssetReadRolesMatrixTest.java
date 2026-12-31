package com.jc.oa.permission;

import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 资产四键策略登记 (ADR 0027): 退役硬编码 readRoles 白名单，四键与 assetSelf 统一 readRoles=["*"]，
 * 运行时由 AssetReadController 显式校验 act:asset.view 权限点控制访问。
 */
class AssetReadRolesMatrixTest {

    private final PermissionPolicy policy = new PermissionPolicy();
    private final BootstrapNarrower narrower = new BootstrapNarrower(policy);

    @Test
    @DisplayName("ADR 0027: 资产四键退役硬编码 readRoles，统一 readRoles=[*] + 无非供应商 denyBases")
    void assetReadRolesWhitelistPinned() {
        for (String key : List.of("assetItems", "assetLogs", "assetWarn", "assetRepairs")) {
            assertThat(policy.readRule(key).readRoles()).as("读键 " + key + " 的 readRoles")
                    .containsExactly("*");
            assertThat(policy.readRule(key).denyBases()).as("读键 " + key + " 的 denyBases")
                    .isEmpty();
        }
        assertThat(policy.readRule("assetSelf").readRoles()).containsExactly("*");
    }

    @Test
    @DisplayName("代表基线两格: ReadGate 不再按基线硬拦 assetItems（由控制器显式 act:asset.view 控制）")
    void representativeBaseCells() {
        Map<String, Object> tables = new LinkedHashMap<>();
        tables.put("assetItems", List.of(Map.of("id", "A-1")));
        tables.put("assetSelf", List.of(Map.of("id", "A-1")));

        Map<String, Object> employee = NarrowForTests.narrow(narrower, tables,
                new RoleView("employee", "employee", false, "serverFiltered", List.of(), "矩阵操作员"));
        assertThat(employee).containsKey("assetItems").containsKey("assetSelf");

        Map<String, Object> admin = NarrowForTests.narrow(narrower, tables,
                new RoleView("admin", "admin", true, "serverFiltered", List.of(), "管理员"));
        assertThat(admin).containsKey("assetItems");
    }
}