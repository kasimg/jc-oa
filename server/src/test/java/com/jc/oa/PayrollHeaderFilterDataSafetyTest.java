package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 薪酬表头筛选三条数据安全红线真库集成测试:
 * 1) 保密区 zone=0/zone=1 隔离与 403 越权拦截;
 * 2) 总部按人/组织数据范围 (OrgDataScopeService) 列表与分面同口径隔离;
 * 3) 基地薪酬跨基地/仅查看/出纳拆权与基地-总部隔离。
 */
@Tag("data-safety")
class PayrollHeaderFilterDataSafetyTest extends BaseOperatingPayrollTestSupport {

    private static final String OK = "OK";
    private static final String P_HQ = "/api/payroll";
    private static final String P_CONF = "/api/payroll-confidential";
    private static final String P_BASE = "/api/base-operating/payroll";
    private static final String FACET_LABELS = "$.data.rows.items[*].label";
    private static final String Q_EMP_FACET = "?facetCol=employeeName";
    private static final String Q_NAME_FACET = "?facetCol=name";

    @AfterEach
    void cleanupSafetyFixtures() {
        bopJdbc.update("delete from hros_sal_slip_batch where name like 'SDS-%'");
        bopJdbc.update("delete from hros_sal_payslip where employee_id in "
                + "(select id from hros_employee where emp_no like 'SDS-%')");
        bopJdbc.update("delete from hros_sal_pay_batch where name like 'SDS-%'");
        bopJdbc.update("delete from hros_sal_settlement where employee_id in "
                + "(select id from hros_employee where emp_no like 'SDS-%')");
        bopJdbc.update("delete from hros_sal_monthly where employee_id in "
                + "(select id from hros_employee where emp_no like 'SDS-%')");
        bopJdbc.update("delete from hros_sal_group where att_group_id in "
                + "(select id from hros_att_group where name like 'SDS-%')");
        bopJdbc.update("delete from hros_sal_archive where employee_id in "
                + "(select id from hros_employee where emp_no like 'SDS-%')");
        bopJdbc.update("delete from hros_sal_item where name like 'SDS-%'");
        bopJdbc.update("delete from hros_att_group_member where employee_id in "
                + "(select id from hros_employee where emp_no like 'SDS-%')");
        bopJdbc.update("delete from hros_att_group where name like 'SDS-%'");
        bopJdbc.update("delete from hros_employee where emp_no like 'SDS-%'");
        bopJdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username like 'sds_%')");
        bopJdbc.update("delete from sys_user where username like 'sds_%'");
        bopJdbc.update("delete from hros_department where id in (919208, 919209)");
    }

    @Test
    @DisplayName("红线1: 普通薪酬操作员不可通过保密区 facets 探测，普通区与保密区双向隔离")
    void confidentialZoneIsolationAcrossListAndFacets() {
        long confDept = bopJdbc.queryForObject("select id from hros_department where name = '镇江保密区'"
                + " and deleted = false order by id limit 1", Long.class);
        long confEmp = insertEmp(null, "SDS-CONF1", "保密探测甲", confDept, false);
        long hqEmp = insertEmp(null, "SDS-HQ1", "普通探测乙", DEPT_HQ, false);
        long hqItem = bopJdbc.queryForObject("select id from hros_sal_item where zone = 0 and deleted = false limit 1",
                Long.class);
        long cfItem = bopJdbc.queryForObject("select id from hros_sal_item where zone = 1 and deleted = false limit 1",
                Long.class);
        bopJdbc.update("insert into hros_sal_archive (employee_id, enable_date, item_values, source, zone)"
                + " values (?, '2026-04-01', ?::jsonb, 1, 1), (?, '2026-04-01', ?::jsonb, 1, 0)",
                confEmp, "[{\"itemId\":" + cfItem + ",\"amount\":9999}]",
                hqEmp, "[{\"itemId\":" + hqItem + ",\"amount\":3333}]");
        bopJdbc.update("insert into hros_sal_settlement (employee_id, settlement_date, total_amount, zone)"
                + " values (?, '2026-04-15', 4500, 1), (?, '2026-04-15', 2500, 0)", confEmp, hqEmp);
        bopJdbc.update("insert into hros_sal_pay_batch (name, stat_year, stat_month, status, zone)"
                + " values ('SDS-保密发薪', 2026, 4, 1, 1), ('SDS-普通发薪', 2026, 4, 1, 0)");

        String confCookie = createConfHrUser(confDept);
        assertThat(statusGet(cookieHqPayroll, P_CONF + "/archives/facets" + Q_EMP_FACET)).isEqualTo(403);
        assertThat(statusGet(cookieHqPayroll, P_CONF + "/monthlies/facets" + Q_EMP_FACET)).isEqualTo(403);
        assertThat(facetLabels(confCookie, P_HQ + "/archives/facets" + Q_EMP_FACET + "&facetKw=保密"))
                .doesNotContain("保密探测甲");

        assertThat(facetLabels(cookieHqPayroll, P_HQ + "/archives/facets" + Q_EMP_FACET + "&facetKw=保密"))
                .doesNotContain("保密探测甲");
        assertThat(facetLabels(cookieHqPayroll, P_HQ + "/settlements/facets" + Q_EMP_FACET))
                .doesNotContain("保密探测甲");
        assertThat(facetLabels(cookieHqPayroll, P_HQ + "/pay-batches/facets" + Q_NAME_FACET))
                .doesNotContain("SDS-保密发薪");

        assertThat(facetLabels(confCookie, P_CONF + "/archives/facets" + Q_EMP_FACET))
                .contains("保密探测甲").doesNotContain("普通探测乙");
        assertThat(facetLabels(confCookie, P_CONF + "/pay-batches/facets" + Q_NAME_FACET))
                .contains("SDS-保密发薪").doesNotContain("SDS-普通发薪");
    }

    @Test
    @DisplayName("红线2: 总部按组织数据域隔离，受限操作员列表与 facets 均不可越权探测隐藏员工")
    void orgDataScopeIsolationAcrossListAndFacets() {
        insertDept(919208L, "数据域可见部", 2, DEPT_HQ);
        insertDept(919209L, "数据域隐藏部", 2, DEPT_HQ);
        long visEmp = insertEmp("sds_scoped", "SDS-VIS1", "域内员工甲", 919208L, true);
        long hidEmp = insertEmp(null, "SDS-HID1", "域外员工乙", 919209L, false);
        long scopedUid = userIdOf("sds_scoped");
        bopJdbc.update("update sys_user set data_scope = 3 where id = ?", scopedUid);
        grantPoints("sds_scoped", "sds_role_scoped", "menu:payroll", "page:payroll", "act:payroll.view");
        String scopedCookie = loginSession("sds_scoped", PASSWORD);
        long sgId = seedOrgScopeRows(visEmp, hidEmp);

        String mq = "?groupId=" + sgId + "&year=2026&month=4";
        assertScopedEndpoint(scopedCookie, P_HQ + "/archives", Q_EMP_FACET);
        assertScopedEndpoint(scopedCookie, P_HQ + "/archive-grid" + mq, "&facetCol=employeeName");
        assertScopedEndpoint(scopedCookie, P_HQ + "/monthlies" + mq, "&facetCol=employeeName");
        assertScopedEndpoint(scopedCookie, P_HQ + "/monthly-grid" + mq, "&facetCol=employeeName");
        assertScopedEndpoint(scopedCookie, P_HQ + "/settlements", Q_EMP_FACET);
    }

    private long seedOrgScopeRows(long visEmp, long hidEmp) {
        long itemId = bopJdbc.queryForObject("select id from hros_sal_item where zone = 0 and deleted = false limit 1",
                Long.class);
        long tplId = bopJdbc.queryForObject("select id from hros_sal_template where zone = 0 and deleted = false limit 1",
                Long.class);
        long attId = bopJdbc.queryForObject("insert into hros_att_group (name, workdays, attendance_type, enabled)"
                + " values ('SDS-作用域组', 31, 1, true) returning id", Long.class);
        bopJdbc.update("insert into hros_att_group_member (group_id, employee_id) values (?, ?), (?, ?)",
                attId, visEmp, attId, hidEmp);
        long sgId = bopJdbc.queryForObject("insert into hros_sal_group (att_group_id, pay_day, template_id, zone)"
                + " values (?, 15, ?, 0) returning id", Long.class, attId, tplId);
        bopJdbc.update("insert into hros_sal_archive (employee_id, enable_date, item_values, source, zone)"
                + " values (?, '2026-04-01', ?::jsonb, 1, 0), (?, '2026-04-01', ?::jsonb, 1, 0)",
                visEmp, "[{\"itemId\":" + itemId + ",\"amount\":4000}]",
                hidEmp, "[{\"itemId\":" + itemId + ",\"amount\":9000}]");
        bopJdbc.update("insert into hros_sal_monthly (employee_id, group_id, template_id, stat_year, stat_month,"
                + " gross_amount, net_amount, item_values, status, zone) values"
                + " (?, ?, ?, 2026, 4, 4000, 3900, ?::jsonb, 1, 0),"
                + " (?, ?, ?, 2026, 4, 9000, 8800, ?::jsonb, 1, 0)",
                visEmp, sgId, tplId, "[{\"itemId\":" + itemId + ",\"amount\":4000}]",
                hidEmp, sgId, tplId, "[{\"itemId\":" + itemId + ",\"amount\":9000}]");
        bopJdbc.update("insert into hros_sal_settlement (employee_id, settlement_date, total_amount, zone)"
                + " values (?, '2026-04-12', 1100, 0), (?, '2026-04-12', 2200, 0)", visEmp, hidEmp);
        return sgId;
    }

    private void assertScopedEndpoint(String cookie, String path, String facetQuery) {
        String sep = path.contains("?") ? "&" : "?";
        String probe = getUri(cookie, path + sep + "colFilters=" + enc("{\"employeeName\":{\"contains\":\"域外\"}}"));
        assertThat(probe).doesNotContain("域外员工乙");
        String facetsPath = path.contains("?")
                ? path.replace("?", "/facets?") + facetQuery + "&facetKw=" + enc("域外")
                : path + "/facets" + facetQuery + "&facetKw=" + enc("域外");
        assertThat(facetLabels(cookie, facetsPath)).doesNotContain("域外员工乙");
    }

    @Test
    @DisplayName("红线3: 基地薪酬所有 facets 端点严防跨基地探测、只读/出纳越权及总部混串")
    void basePayrollIsolationAcrossFacetsAndRoles() {
        toggleOperating(baseA, true);
        toggleOperating(baseB, true);
        bopJdbc.update("insert into hros_sal_item (name, category, sort_order, enabled, zone, base_id)"
                + " values ('SDS-基地B项目', 1, 99, true, 2, ?), ('SDS-总部项目', 1, 99, true, 0, null)", baseB);
        bopJdbc.update("insert into hros_sal_pay_batch (name, stat_year, stat_month, status, zone, base_id)"
                + " values ('SDS-基地A发薪', 2026, 4, 1, 2, ?), ('SDS-基地B发薪', 2026, 4, 1, 2, ?)", baseA, baseB);
        bopJdbc.update("insert into hros_sal_slip_batch (name, stat_year, stat_month, status, slip_count, zone,"
                + " base_id) values ('SDS-基地A条批', 2026, 4, 1, 1, 2, ?),"
                + " ('SDS-基地B条批', 2026, 4, 1, 1, 2, ?)", baseA, baseB);

        for (String sub : List.of("items", "templates", "archives", "archive-grid", "monthlies",
                "monthly-grid", "pay-batches", "slip-batches", "op-logs", "perf-rules")) {
            String col = ("op-logs".equals(sub) || "perf-rules".equals(sub))
                    ? ("op-logs".equals(sub) ? "target" : "configured")
                    : (sub.contains("archive") || sub.contains("monthly") ? "employeeName" : "name");
            assertThat(code(getUri(cookiePayrollA, P_BASE + "/" + sub + "/facets?baseId=" + baseB
                    + "&facetCol=" + col))).isEqualTo("BASEOP-1001");
        }

        assertThat(code(getUri(cookieViewOnly, P_BASE + "/archives/facets?baseId=" + baseA
                + "&facetCol=employeeName"))).isEqualTo("BASEOP-1007");
        assertThat(code(getUri(cookieViewOnly, P_BASE + "/pay-batches/facets?baseId=" + baseA
                + "&facetCol=name"))).isEqualTo("BASEOP-1007");

        assertThat(code(getUri(cookiePayConfirm, P_BASE + "/pay-batches/facets?baseId=" + baseA
                + "&facetCol=name"))).isEqualTo(OK);
        assertThat(code(getUri(cookiePayConfirm, P_BASE + "/slip-batches/facets?baseId=" + baseA
                + "&facetCol=name"))).isEqualTo("BASEOP-1007");

        assertThat(facetLabels(cookiePayrollA, P_BASE + "/items/facets?baseId=" + baseA + "&facetCol=name"))
                .doesNotContain("SDS-基地B项目", "SDS-总部项目");
        assertThat(facetLabels(cookiePayrollA, P_BASE + "/pay-batches/facets?baseId=" + baseA + "&facetCol=name"))
                .contains("SDS-基地A发薪").doesNotContain("SDS-基地B发薪");
        assertThat(facetLabels(cookiePayrollA, P_BASE + "/slip-batches/facets?baseId=" + baseA + "&facetCol=name"))
                .contains("SDS-基地A条批").doesNotContain("SDS-基地B条批");
    }

    private String createConfHrUser(long confDeptId) {
        insertEmp("sds_conf_hr", "SDS-CONF-HR", "保密测试人", confDeptId, true);
        grantPoints("sds_conf_hr", "sds_role_conf",
                "menu:payroll-confidential", "page:payroll-confidential", "act:payrollConf.view");
        return loginSession("sds_conf_hr", PASSWORD);
    }

    private String getUri(String sessionCookie, String pathAndQuery) {
        return rest.exchange(URI.create(pathAndQuery), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(sessionCookie)), String.class).getBody();
    }

    private int statusGet(String sessionCookie, String pathAndQuery) {
        ResponseEntity<String> resp = rest.exchange(URI.create(pathAndQuery), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(sessionCookie)), String.class);
        return resp.getStatusCode().value();
    }

    private List<String> facetLabels(String sessionCookie, String url) {
        return JsonPath.read(getUri(sessionCookie, url), FACET_LABELS);
    }

    private static String enc(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8);
    }
}
