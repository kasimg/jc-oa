package com.jc.oa;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工单 02 扩展阶段权限点验收（ADR 0027）：
 * V483 迁移与 db/seed/auth.sql §42 双写 — 15 个新增 act 点（8 个页签权限点 + 4 个原非供应商 denyBases 显式点
 * + 3 个原写死 readRoles 显式查看点）的挂点 / sys_role_menu 授权 / 载体 points 三轨与基线表逐项一致，且重放幂等。
 */
@Tag("data-safety")
public class ExpandTabPointsSeedTest extends SysadminTestSupport {

    private static final String V483 = "src/main/resources/db/migration/V483__expand_tab_points.sql";

    private static final Set<String> ALL_INTERNAL_EXCEPT_EMP_PM = Set.of(
            "admin", "gm", "bdirector", "pdirector", "odirector", "business", "finance", "hr");
    private static final Set<String> ALL_INTERNAL_EXCEPT_EMP_PM_HR = Set.of(
            "admin", "gm", "bdirector", "pdirector", "odirector", "business", "finance");
    private static final Set<String> ALL_INTERNAL = Set.of(
            "admin", "gm", "bdirector", "pdirector", "odirector", "business", "finance", "hr",
            "pm", "pa", "employee");
    private static final Set<String> BANK_COACCT_ROLES = Set.of(
            "finance", "admin", "bdirector", "gm", "odirector");
    private static final Set<String> ASSET_VIEW_ROLES = Set.of(
            "admin", "gm", "bdirector", "odirector", "pdirector", "hr", "assetadmin");

    private static final List<String> POINTS = List.of(
            "act:customer.tab.biz", "act:customer.tab.all", "act:customer.map.view",
            "act:contract.tab.owner", "act:contract.tab.all",
            "act:settle.bill.biz", "act:settle.bill.all", "act:settle.balance.view",
            "act:reim.tab.mine", "act:reim.tab.all",
            "act:inquiry.view", "act:pricingHistory.all",
            "act:asset.view", "act:coacct.view", "act:bank.view");

    private static final Map<String, String> PARENTS = Map.ofEntries(
            Map.entry("act:customer.tab.biz", "page:customers"),
            Map.entry("act:customer.tab.all", "page:customers"),
            Map.entry("act:customer.map.view", "page:customers"),
            Map.entry("act:contract.tab.owner", "page:contracts"),
            Map.entry("act:contract.tab.all", "page:contracts"),
            Map.entry("act:settle.bill.biz", "page:settle"),
            Map.entry("act:settle.bill.all", "page:settle"),
            Map.entry("act:settle.balance.view", "page:settle"),
            Map.entry("act:reim.tab.mine", "page:reim"),
            Map.entry("act:reim.tab.all", "page:reim"),
            Map.entry("act:inquiry.view", "page:inquiry"),
            Map.entry("act:pricingHistory.all", "page:pricingHistory"),
            Map.entry("act:asset.view", "page:assets"),
            Map.entry("act:coacct.view", "page:coacct"),
            Map.entry("act:bank.view", "page:bank"));

    private static final Map<String, Set<String>> GRANTS = Map.ofEntries(
            Map.entry("act:customer.tab.biz", Set.of("admin", "business", "bdirector")),
            Map.entry("act:customer.tab.all", ALL_INTERNAL_EXCEPT_EMP_PM),
            Map.entry("act:customer.map.view", ALL_INTERNAL_EXCEPT_EMP_PM),
            Map.entry("act:contract.tab.owner",
                    Set.of("admin", "business", "bdirector", "pm", "pa", "employee", "assetadmin", "approval_staff")),
            Map.entry("act:contract.tab.all", ALL_INTERNAL_EXCEPT_EMP_PM),
            Map.entry("act:settle.bill.biz",
                    Set.of("admin", "business", "bdirector", "pm", "pa", "employee", "assetadmin", "approval_staff")),
            Map.entry("act:settle.bill.all", ALL_INTERNAL_EXCEPT_EMP_PM),
            Map.entry("act:settle.balance.view", ALL_INTERNAL_EXCEPT_EMP_PM_HR),
            Map.entry("act:reim.tab.mine", Set.of("admin", "gm", "bdirector", "pdirector", "odirector",
                    "business", "finance", "hr", "pm", "pa", "employee", "assetadmin", "approval_staff")),
            Map.entry("act:reim.tab.all", ALL_INTERNAL_EXCEPT_EMP_PM),
            Map.entry("act:inquiry.view", ALL_INTERNAL_EXCEPT_EMP_PM_HR),
            Map.entry("act:pricingHistory.all", ALL_INTERNAL_EXCEPT_EMP_PM_HR),
            Map.entry("act:asset.view", ASSET_VIEW_ROLES),
            Map.entry("act:coacct.view", BANK_COACCT_ROLES),
            Map.entry("act:bank.view", BANK_COACCT_ROLES));

    private static final List<String> ROLES = List.of(
            "admin", "business", "pm", "supplier", "finance",
            "pdirector", "bdirector", "gm", "odirector", "hr", "employee", "pa", "assetadmin",
            "approval_staff");

    @Test
    @DisplayName("V483 + seed §42 双写: 15 个新增点挂点 / sys_role_menu / 载体 points 三轨一致")
    void catalogGrantsAndCarrierPointsMatchBaseline() throws Exception {
        getJson("/api/sysadmin/roles");
        assertThat(jdbc.queryForObject(
                "select count(*) from flyway_schema_history where version = '483'", Integer.class))
                .as("V483 在 flyway_schema_history 里恰好一行").isEqualTo(1);
        assertThat(catalogRows()).isEqualTo(PARENTS);
        assertThat(roleMenuGrants()).isEqualTo(expectedGrants());
        Map<String, List<String>> carriers = carrierPoints();
        for (String role : ROLES) {
            if (!carriers.containsKey(role)) {
                continue;
            }
            List<String> points = carriers.getOrDefault(role, List.of());
            for (String point : POINTS) {
                assertThat(points.contains(point))
                        .as("角色 %s 载体点 %s 与基线授予表一致", role, point)
                        .isEqualTo(GRANTS.get(point).contains(role));
            }
        }
    }

    @Test
    @DisplayName("V483 与 seed §42 重放幂等: 两次重放目录/授权/载体不增不重")
    void replaysAreIdempotent() throws Exception {
        getJson("/api/sysadmin/roles");
        int menusBefore = count("sys_menu");
        int roleMenusBefore = count("sys_role_menu");
        Map<String, List<String>> pointsBefore = carrierPoints();
        replay(V483);
        replay(V483);
        replay(SEED);
        replay(SEED);
        assertThat(count("sys_menu")).as("重放不新增目录行").isEqualTo(menusBefore);
        assertThat(count("sys_role_menu")).as("重放不新增授权行").isEqualTo(roleMenusBefore);
        assertThat(carrierPoints()).as("重放不重复追加载体点").isEqualTo(pointsBefore);
    }

    private Map<String, String> catalogRows() {
        Map<String, String> out = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "select c.perms, p.perms as parent_perms, c.menu_type from sys_menu c"
                        + " left join sys_menu p on p.id = c.parent_id")) {
            String perms = (String) row.get("perms");
            if (perms == null || !PARENTS.containsKey(perms)) {
                continue;
            }
            assertThat(out.put(perms, String.valueOf(row.get("parent_perms"))))
                    .as("目录点 %s 重复", perms).isNull();
            assertThat(((Number) row.get("menu_type")).intValue()).isEqualTo(2);
        }
        return out;
    }

    private Set<String> roleMenuGrants() {
        Set<String> out = new HashSet<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "select r.role_key, m.perms from sys_role_menu rm"
                        + " join sys_role r on r.id = rm.role_id"
                        + " join sys_menu m on m.id = rm.menu_id"
                        + " where r.deleted = false")) {
            String perms = (String) row.get("perms");
            if (perms != null && PARENTS.containsKey(perms)) {
                out.add(row.get("role_key") + "|" + perms);
            }
        }
        return out;
    }

    private Set<String> expectedGrants() {
        Set<String> existingRoles = new HashSet<>(jdbc.queryForList(
                "select role_key from sys_role where deleted = false", String.class));
        Set<String> out = new HashSet<>();
        GRANTS.forEach((point, roles) -> roles.stream()
                .filter(existingRoles::contains)
                .forEach(role -> out.add(role + "|" + point)));
        return out;
    }

    private Map<String, List<String>> carrierPoints() {
        Map<String, List<String>> out = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "select r.role_key, jsonb_array_elements_text(f.data->'points') as point"
                        + " from sys_field_data f join sys_role r on r.id = f.biz_id"
                        + " where f.biz_object = 'sysadmin.role' and r.deleted = false"
                        + " and jsonb_typeof(f.data->'points') = 'array'")) {
            String roleKey = (String) row.get("role_key");
            if (ROLES.contains(roleKey)) {
                out.computeIfAbsent(roleKey, k -> new ArrayList<>()).add((String) row.get("point"));
            }
        }
        return out;
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private void replay(String path) throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(conn,
                    new EncodedResource(new FileSystemResource(path), StandardCharsets.UTF_8));
        }
    }
}
