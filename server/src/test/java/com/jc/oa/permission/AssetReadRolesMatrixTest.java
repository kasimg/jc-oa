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
 * 资产四键 readRoles 白名单换格登记 (固资数据权限刀切片 2, 2026-12-17 用户拍板)。
 *
 * <p>readRoles 收敛白名单 = admin/gm/bdirector/odirector/hr/assetadmin (名单 = seed 载体持
 * menu:assets 的角色); 名单外基线整键不发, 普通员工自见走 assetSelf (键维持 *)。金矩阵主表
 * DENY_TABLE 已按拦截格口径登记 (PermissionGoldenMatrixTest), 本类补「白名单逐键钉死」+
 * 「代表基线拦/放两格」的专项断言 —— 改名单/词面必须过本类。</p>
 */
class AssetReadRolesMatrixTest {

    /** 白名单六角色 (与生成器 READ_ROLES asset 四键同词表) */
    private static final List<String> ASSET_READERS =
            List.of("admin", "gm", "bdirector", "odirector", "pdirector", "hr", "assetadmin");

    private final PermissionPolicy policy = new PermissionPolicy();
    private final BootstrapNarrower narrower = new BootstrapNarrower(policy);

    @Test
    @DisplayName("白名单逐键钉死: 资产四键 readRoles = 七角色 (V330 补 pdirector), assetSelf 维持 *")
    void assetReadRolesWhitelistPinned() {
        for (String key : List.of("assetItems", "assetLogs", "assetWarn", "assetRepairs")) {
            assertThat(policy.readRule(key).readRoles()).as("读键 " + key + " 的 readRoles")
                    .containsExactlyElementsOf(ASSET_READERS);
        }
        assertThat(policy.readRule("assetSelf").readRoles()).containsExactly("*"); // 自助键维持全员
    }

    @Test
    @DisplayName("代表基线两格: employee 整键拒 / admin 原样透传 (与金矩阵 DENY_TABLE 同口径)")
    void representativeBaseCells() {
        Map<String, Object> tables = new LinkedHashMap<>();
        tables.put("assetItems", List.of(Map.of("id", "A-1")));
        tables.put("assetSelf", List.of(Map.of("id", "A-1")));

        Map<String, Object> employee = NarrowForTests.narrow(narrower, tables,
                new RoleView("employee", "employee", false, "mine", List.of(), "矩阵操作员"));
        assertThat(employee).doesNotContainKey("assetItems"); // 名单外整键不发
        assertThat(employee).containsKey("assetSelf"); // 自助键照发 (行裁在 service 身份闸)

        Map<String, Object> admin = NarrowForTests.narrow(narrower, tables,
                new RoleView("admin", "admin", true, "all", List.of(), "管理员"));
        assertThat(admin).containsKey("assetItems"); // 白名单内原样透传
    }
}