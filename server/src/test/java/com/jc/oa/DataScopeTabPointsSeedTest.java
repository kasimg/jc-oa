package com.jc.oa;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数据域页签权限地基验收 (docs/任务计划-数据域页签权限-2026-12-17.md §3.3):
 * V310 迁移与 db/seed/auth.sql 末尾追加块双写 — 9 个在用 act 点挂点 / 默认授予 / 载体 points 三轨
 * 与表逐项一致 (旧月报两签与付款许可点已由 V421 下线), 重放幂等; seed/settle.sql 13 条 settle_apply.created_by 全 NULL。
 */
@Tag("data-safety")
public class DataScopeTabPointsSeedTest extends SysadminTestSupport {

    private static final String V310 = "src/main/resources/db/migration/V310__data_scope_tab_points.sql";
    private static final String SETTLE_SEED = "db/seed/settle.sql";

    private static final List<String> POINTS = List.of(
            "act:project.tab.pm", "act:project.tab.biz", "act:project.tab.member",
            "act:project.tab.assistant", "act:project.tab.all",
            "act:settle.tab.record", "act:settle.tab.bill",
            "act:settle.tab.urge", "act:settle.record.all");

    private static final Map<String, String> PARENTS = Map.ofEntries(
            Map.entry("act:project.tab.pm", "page:projects"),
            Map.entry("act:project.tab.biz", "page:projects"),
            Map.entry("act:project.tab.member", "page:projects"),
            Map.entry("act:project.tab.assistant", "page:projects"),
            Map.entry("act:project.tab.all", "page:projects"),
            Map.entry("act:settle.tab.record", "page:settle"),
            Map.entry("act:settle.tab.bill", "page:settle"),
            Map.entry("act:settle.tab.urge", "page:settle"),
            Map.entry("act:settle.record.all", "page:settle"));

    private static final Map<String, Set<String>> GRANTS = Map.ofEntries(
            Map.entry("act:project.tab.pm",
                    Set.of("admin", "pm", "pa", "employee", "assetadmin", "approval_staff")),
            Map.entry("act:project.tab.biz", Set.of("admin", "business")),
            Map.entry("act:project.tab.member", Set.of("admin", "pa", "employee", "assetadmin", "approval_staff")),
            Map.entry("act:project.tab.assistant", Set.of("admin", "pa", "employee", "assetadmin", "approval_staff")),
            Map.entry("act:project.tab.all", Set.of("admin", "pdirector", "bdirector", "gm", "odirector",
                    "finance", "business", "hr")),
            Map.entry("act:settle.tab.record",
                    Set.of("admin", "pm", "business", "finance", "pdirector", "bdirector", "gm", "odirector")),
            Map.entry("act:settle.tab.bill",
                    Set.of("admin", "business", "finance", "pdirector", "bdirector", "gm", "odirector")),
            Map.entry("act:settle.tab.urge",
                    Set.of("admin", "business", "finance", "pdirector", "bdirector", "gm", "odirector")),
            Map.entry("act:settle.record.all",
                    Set.of("admin", "business", "finance", "pdirector", "bdirector", "gm", "odirector",
                            "hr")));

    private static final List<String> ROLES = List.of("admin", "business", "pm", "supplier", "finance",
            "pdirector", "bdirector", "gm", "odirector", "hr", "employee", "pa", "assetadmin",
            "approval_staff");

    @Test
    @DisplayName("V310 + seed §15 双写: 9 个在用点挂点/角色授权/载体 points 一致 (旧月报两签已退役)")
    void catalogGrantsAndCarrierPointsMatchPlan() throws Exception {
        getJson("/api/sysadmin/roles");
        assertThat(jdbc.queryForObject(
                "select count(*) from flyway_schema_history where version = '309'", Integer.class))
                .as("V310 在 flyway_schema_history 里恰好一行").isEqualTo(1);
        assertThat(catalogRows()).isEqualTo(PARENTS);
        assertThat(roleMenuGrants()).isEqualTo(expectedGrants());
        Map<String, List<String>> carriers = carrierPoints();
        for (String role : ROLES) {
            List<String> points = carriers.getOrDefault(role, List.of());
            for (String point : POINTS) {
                assertThat(points.contains(point)).as("角色 %s 载体点 %s 与 §3.3 授予表一致", role, point)
                        .isEqualTo(GRANTS.get(point).contains(role));
            }
        }
    }

    @Test
    @DisplayName("V310 与 seed §15 重放幂等: 两次重放目录/授权/载体不增不重")
    void replaysAreIdempotent() throws Exception {
        getJson("/api/sysadmin/roles");
        int menusBefore = count("sys_menu");
        int roleMenusBefore = count("sys_role_menu");
        Map<String, List<String>> pointsBefore = carrierPoints();
        replay(V310);
        replay(V310);
        replay(SEED);
        replay(SEED);
        assertThat(count("sys_menu")).as("重放不新增目录行").isEqualTo(menusBefore);
        assertThat(count("sys_role_menu")).as("重放不新增授权行").isEqualTo(roleMenusBefore);
        assertThat(carrierPoints()).as("重放不重复追加载体点").isEqualTo(pointsBefore);
    }

    @Test
    @DisplayName("V421 退役: 旧月报两签/付款许可点从目录、授权与载体 points 清理干净")
    void retiredMonthAndPermitPointsRemoved() throws Exception {
        getJson("/api/sysadmin/roles");
        String retired = "('act:settle.permit', 'act:settle.tab.projMonth', 'act:settle.tab.payMonth')";
        assertThat(jdbc.queryForObject("select count(*) from sys_menu where perms in " + retired, Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from sys_role_menu rm join sys_menu m on m.id = rm.menu_id"
                + " where m.perms in " + retired, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from sys_field_data where biz_object = 'sysadmin.role'"
                + " and jsonb_typeof(data->'points') = 'array' and (data->'points' @> '[\"act:settle.permit\"]'::jsonb"
                + " or data->'points' @> '[\"act:settle.tab.projMonth\"]'::jsonb"
                + " or data->'points' @> '[\"act:settle.tab.payMonth\"]'::jsonb)", Integer.class)).isZero();
    }

    @Test
    @DisplayName("seed/settle.sql: 13 条 settle_apply.created_by 全 NULL")
    void settleSeedCreatedByAllNull() throws Exception {
        String sql = Files.readString(Path.of(SETTLE_SEED), StandardCharsets.UTF_8);
        int start = sql.indexOf("INSERT INTO settle_apply (");
        int end = sql.indexOf("INSERT INTO settle_apply_line");
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        String block = sql.substring(start, end);
        assertThat(countMatches(block, "(?m)^\\s+\\(\\d+,\\s+'SA-")).as("13 条结算申请").isEqualTo(13);
        assertThat(countMatches(block, "(?m)^\\s+NULL, '2026-")).as("created_by 全 NULL").isEqualTo(13);
        assertThat(countMatches(block, "(?m)^\\s+1, '2026-")).as("不再有 created_by=1").isZero();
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

    private static Set<String> expectedGrants() {
        Set<String> out = new HashSet<>();
        GRANTS.forEach((point, roles) -> roles.forEach(role -> out.add(role + "|" + point)));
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

    private static int countMatches(String text, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }
}
