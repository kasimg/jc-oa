package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 工作汇报全员/部门视图与角色部门范围集成测试 (真 HTTP + 真 PG):
 * 权限点闸、角色部门配置/继承并集、筛选分页、部门列与部门筛选、动态调岗跟随。
 */
class WorkReportAdminFlowTest extends WorkReportAdminTestSupport {

    @Test
    @DisplayName("全员汇报: 权限点闸 + 跨部门可见 + 部门列/部门筛选 + 周期范围/关键字/分页 + 非法日期报错")
    void allReportsAccessAndQuery() {
        insertReport(aId, "甲本部门", LocalDate.of(2026, 11, 1), "甲本部门日报 关键字Alpha");
        insertReport(subId, "子部门乙", LocalDate.of(2026, 11, 2), "子部门汇报 关键字Beta");
        insertReport(bId, "兄弟部门丙", LocalDate.of(2026, 11, 3), "乙兄弟部门汇报 关键字Gamma");
        insertReport(aId, "甲本部门", LocalDate.of(2026, 10, 15), "旧日报 关键字Old");

        assertThat(code(getAs(aCookie, READ + "?tab=all"))).isEqualTo("REPORT-1020");
        String all = getAs(mgrCookie, READ + "?tab=all&page=1&size=20");
        assertThat(code(all)).isEqualTo("OK");
        assertThat(JsonPath.parse(all).read("$.data.access.canViewAll", Boolean.class)).isTrue();
        assertThat(JsonPath.parse(all).read("$.data.access.canManageWhitelist", Boolean.class)).isTrue();
        assertThat(JsonPath.parse(all).read("$.data.rows.total", Integer.class)).isEqualTo(4);
        assertThat(JsonPath.parse(all).read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("兄弟部门丙", "子部门乙", "甲本部门", "甲本部门");
        assertThat(JsonPath.parse(all).read("$.data.rows.rows[*].departmentName", List.class))
                .containsExactly("汇报测试B部", "汇报测试A子部", "汇报测试A部", "汇报测试A部");

        String range = getAs(mgrCookie, READ + "?tab=all&startDate=2026-11-01&endDate=2026-11-02");
        assertThat(JsonPath.parse(range).read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("子部门乙", "甲本部门");
        String kw = getAs(mgrCookie, READ + "?tab=all&keyword=关键字Beta");
        assertThat(JsonPath.parse(kw).read("$.data.rows.total", Integer.class)).isEqualTo(1);
        assertThat(JsonPath.parse(kw).read("$.data.rows.rows[0].reporterName", String.class))
                .isEqualTo("子部门乙");
        String paged = getAs(mgrCookie, READ + "?tab=all&page=2&size=1");
        assertThat(JsonPath.parse(paged).read("$.data.rows.rows.length()", Integer.class)).isEqualTo(1);
        String subOnly = getAs(mgrCookie, READ + "?tab=all&departmentId=" + deptASub);
        assertThat(JsonPath.parse(subOnly).read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("子部门乙");
        assertThat(code(getAs(mgrCookie, READ + "?tab=all&startDate=bad"))).isEqualTo("REPORT-1007");
        String mine = getAs(aCookie, READ + "?tab=mine");
        assertThat(JsonPath.parse(mine).read("$.data.access.canViewAll", Boolean.class)).isFalse();
        assertThat(JsonPath.parse(mine).read("$.data.access.canViewDept", Boolean.class)).isFalse();
    }

    @Test
    @DisplayName("部门汇报: 权限点 + 角色多部门范围并集; 列表部门列与按部门子树筛选; 越界筛选空页")
    void deptRoleScopeAndDepartmentFilter() {
        insertReport(aId, "甲本部门", LocalDate.of(2026, 11, 1), "甲本部门日报");
        insertReport(subId, "子部门乙", LocalDate.of(2026, 11, 2), "子部门日报");
        insertReport(bId, "兄弟部门丙", LocalDate.of(2026, 11, 3), "兄弟部门日报");
        ensureRole("wra_dept", "部门汇报角色", List.of());
        assertThat(code(saveRolePointsAsAdmin("wra_dept",
                List.of("menu:workreport", "page:workreport", "act:report.dept"),
                List.of(String.valueOf(deptA))))).isEqualTo("OK");
        granteeCookie = bindRoleAndLogin("wra_grantee", "wra_dept");

        String dept = getAs(granteeCookie, READ + "?tab=dept&page=1&size=20");
        assertThat(JsonPath.parse(dept).read("$.data.access.canViewDept", Boolean.class)).isTrue();
        assertThat(JsonPath.parse(dept).read("$.data.access.deptAll", Boolean.class)).isFalse();
        assertThat(JsonPath.parse(dept).read("$.data.access.deptIds", List.class))
                .containsExactly(String.valueOf(deptA));
        assertThat(JsonPath.parse(dept).read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("子部门乙", "甲本部门");
        assertThat(JsonPath.parse(dept).read("$.data.rows.rows[*].departmentName", List.class))
                .containsExactly("汇报测试A子部", "汇报测试A部");

        String subFilter = getAs(granteeCookie, READ + "?tab=dept&departmentId=" + deptASub);
        assertThat(JsonPath.parse(subFilter).read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("子部门乙");
        for (String bad : List.of(String.valueOf(deptB), "99999999", "bad")) {
            String empty = getAs(granteeCookie, READ + "?tab=dept&departmentId=" + bad);
            assertThat(code(empty)).isEqualTo("OK");
            assertThat(JsonPath.parse(empty).read("$.data.rows.total", Integer.class)).isZero();
            assertThat(JsonPath.parse(empty).read("$.data.rows.rows.length()", Integer.class)).isZero();
        }

        assertThat(code(saveRolePointsAsAdmin("wra_dept",
                List.of("menu:workreport", "page:workreport", "act:report.dept"),
                List.of(String.valueOf(deptA), String.valueOf(deptB))))).isEqualTo("OK");
        String both = getAs(granteeCookie, READ + "?tab=dept");
        assertThat(JsonPath.parse(both).read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("兄弟部门丙", "子部门乙", "甲本部门");
        String bFilter = getAs(granteeCookie, READ + "?tab=dept&departmentId=" + deptB);
        assertThat(JsonPath.parse(bFilter).read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("兄弟部门丙");
    }

    @Test
    @DisplayName("部门汇报: 可见范围跟随汇报人当前档案部门实时变更 (调岗自动跟随)")
    void deptScopeFollowsEmployeeMove() {
        insertReport(aId, "甲本部门", LocalDate.of(2026, 11, 1), "甲本部门日报");
        insertReport(subId, "子部门乙", LocalDate.of(2026, 11, 2), "子部门日报");
        insertReport(bId, "兄弟部门丙", LocalDate.of(2026, 11, 3), "兄弟部门日报");
        ensureRole("wra_dept", "部门汇报角色", List.of());
        saveRolePointsAsAdmin("wra_dept",
                List.of("menu:workreport", "page:workreport", "act:report.dept"),
                List.of(String.valueOf(deptA)));
        granteeCookie = bindRoleAndLogin("wra_grantee", "wra_dept");

        assertThat(JsonPath.parse(getAs(granteeCookie, READ + "?tab=dept"))
                .read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("子部门乙", "甲本部门");
        jdbc.update("update hros_employee set department_id = ? where id = ?", deptB, aEmpId);
        assertThat(JsonPath.parse(getAs(granteeCookie, READ + "?tab=dept"))
                .read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("子部门乙");
        jdbc.update("update hros_employee set department_id = ? where id = ?", deptA, aEmpId);
        assertThat(JsonPath.parse(getAs(granteeCookie, READ + "?tab=dept"))
                .read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("子部门乙", "甲本部门");
    }

    @Test
    @DisplayName("部门汇报: 权限点闸/持点未配部门空列表")
    void deptPermissionAndEmptyRange() {
        assertThat(code(getAs(aCookie, READ + "?tab=dept"))).isEqualTo("REPORT-1021");
        assertThat(statusOfPostAs(aCookie, "/api/sysadmin/role-points",
                Map.of("code", ROLE_WHITELIST_ONLY, "points", List.of()))).isEqualTo(403);

        ensureRole(ROLE_WHITELIST_ONLY, "部门空范围角色", List.of(
                "menu:workreport", "page:workreport", "act:report.dept"));
        granteeCookie = bindRoleAndLogin("wra_grantee", ROLE_WHITELIST_ONLY);
        String empty = getAs(granteeCookie, READ + "?tab=dept");
        assertThat(code(empty)).isEqualTo("OK");
        assertThat(JsonPath.parse(empty).read("$.data.access.canViewDept", Boolean.class)).isTrue();
        assertThat(JsonPath.parse(empty).read("$.data.access.deptIds", List.class)).isEmpty();
        assertThat(JsonPath.parse(empty).read("$.data.rows.total", Integer.class)).isZero();
        assertThat(JsonPath.parse(getAs(granteeCookie,
                READ + "?tab=dept&departmentId=" + deptA)).read("$.data.rows.total", Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("角色部门配置: 非法/停用部门 SYS-0122 零写入; 取消勾选权限点配置保留不生效, 重勾恢复")
    void deptRoleInvalidDeptsAndRetainConfig() {
        ensureRole(ROLE_WHITELIST_ONLY, "部门空范围角色", List.of(
                "menu:workreport", "page:workreport", "act:report.dept"));
        granteeCookie = bindRoleAndLogin("wra_grantee", ROLE_WHITELIST_ONLY);
        String invalid = saveRolePointsAsAdmin(ROLE_WHITELIST_ONLY,
                List.of("menu:workreport", "page:workreport", "act:report.dept"),
                List.of("99999999", "abc"));
        assertThat(code(invalid)).isEqualTo("SYS-0122");
        assertThat(JsonPath.parse(invalid).read("$.message", String.class))
                .contains("99999999").contains("abc");
        jdbc.update("update hros_department set status = 1 where id = ?", deptB);
        try {
            assertThat(code(saveRolePointsAsAdmin(ROLE_WHITELIST_ONLY,
                    List.of("menu:workreport", "page:workreport", "act:report.dept"),
                    List.of(String.valueOf(deptB))))).isEqualTo("SYS-0122");
        } finally {
            jdbc.update("update hros_department set status = 2 where id = ?", deptB);
        }
        assertThat(JsonPath.parse(getAs(granteeCookie, READ + "?tab=dept"))
                .read("$.data.rows.total", Integer.class)).isZero();
        assertThat(code(saveRolePointsAsAdmin(ROLE_WHITELIST_ONLY,
                List.of("menu:workreport", "page:workreport", "act:report.dept"),
                List.of(String.valueOf(deptA))))).isEqualTo("OK");
        assertThat(code(saveRolePointsAsAdmin(ROLE_WHITELIST_ONLY,
                List.of("menu:workreport", "page:workreport"), null))).isEqualTo("OK");
        assertThat(code(getAs(granteeCookie, READ + "?tab=dept"))).isEqualTo("REPORT-1021");
        insertReport(aId, "甲本部门", LocalDate.of(2026, 11, 1), "甲本部门日报");
        assertThat(code(saveRolePointsAsAdmin(ROLE_WHITELIST_ONLY,
                List.of("menu:workreport", "page:workreport", "act:report.dept"), null)))
                .isEqualTo("OK");
        assertThat(JsonPath.parse(getAs(granteeCookie, READ + "?tab=dept"))
                .read("$.data.rows.rows[*].reporterName", List.class)).containsExactly("甲本部门");
    }

    @Test
    @DisplayName("子角色继承父角色部门点与范围并集; admin 部门汇报 deptAll 看全部部门")
    void deptInheritanceUnionAndAdminScope() {
        insertReport(aId, "甲本部门", LocalDate.of(2026, 11, 1), "甲本部门日报");
        insertReport(subId, "子部门乙", LocalDate.of(2026, 11, 2), "子部门日报");
        insertReport(bId, "兄弟部门丙", LocalDate.of(2026, 11, 3), "兄弟部门日报");
        insertPresetRole("wra_parent", "汇报父角色");
        assertThat(code(postAs(adminCookie, "/api/sysadmin/role-create", Map.of(
                "code", "wra_child", "name", "汇报子角色", "base", "employee",
                "parent", "wra_parent")))).isEqualTo("OK");
        assertThat(code(saveRolePointsAsAdmin("wra_parent",
                List.of("menu:workreport", "page:workreport", "act:report.dept"),
                List.of(String.valueOf(deptA))))).isEqualTo("OK");
        assertThat(code(saveRolePointsAsAdmin("wra_child",
                List.of("menu:workreport", "page:workreport"),
                List.of(String.valueOf(deptB))))).isEqualTo("OK");
        granteeCookie = bindRoleAndLogin("wra_grantee", "wra_child");

        String dept = getAs(granteeCookie, READ + "?tab=dept");
        assertThat(JsonPath.parse(dept).read("$.data.access.canViewDept", Boolean.class)).isTrue();
        assertThat(JsonPath.parse(dept).read("$.data.access.deptAll", Boolean.class)).isFalse();
        assertThat(JsonPath.parse(dept).read("$.data.access.deptIds", List.class))
                .containsExactlyInAnyOrder(String.valueOf(deptA), String.valueOf(deptB));
        assertThat(JsonPath.parse(dept).read("$.data.rows.rows[*].reporterName", List.class))
                .containsExactly("兄弟部门丙", "子部门乙", "甲本部门");
        assertThat(JsonPath.parse(getAs(granteeCookie,
                READ + "?tab=dept&departmentId=" + deptASub)).read("$.data.rows.rows[*].reporterName",
                List.class)).containsExactly("子部门乙");
        assertThat(JsonPath.parse(getAs(granteeCookie,
                READ + "?tab=dept&departmentId=" + deptB)).read("$.data.rows.rows[*].reporterName",
                List.class)).containsExactly("兄弟部门丙");

        String adminDept = getAs(adminCookie, READ + "?tab=dept");
        assertThat(JsonPath.parse(adminDept).read("$.data.access.canViewDept", Boolean.class)).isTrue();
        assertThat(JsonPath.parse(adminDept).read("$.data.access.deptAll", Boolean.class)).isTrue();
        assertThat(JsonPath.parse(adminDept).read("$.data.access.deptIds", List.class)).isEmpty();
        assertThat(JsonPath.parse(adminDept).read("$.data.rows.total", Integer.class)).isEqualTo(3);
        assertThat(JsonPath.parse(getAs(adminCookie,
                READ + "?tab=dept&departmentId=" + deptA)).read("$.data.rows.rows[*].reporterName",
                List.class)).containsExactly("子部门乙", "甲本部门");
    }
}