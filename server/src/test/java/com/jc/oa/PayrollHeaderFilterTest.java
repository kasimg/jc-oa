package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 总部薪酬与基地薪酬分页表头筛选、三态排序、交叉分面与非法载荷拦截真库集成测试。
 */
class PayrollHeaderFilterTest extends BaseOperatingPayrollTestSupport {

    private static final String OK = "OK";
    private static final String KEY_ROWS = "$.data.rows.rows";
    private static final String KEY_FACET_ITEMS = "$.data.rows.items";
    private static final String P_HQ = "/api/payroll";
    private static final String P_BASE = "/api/base-operating/payroll";
    private static final String Q_BASE = "?baseId=";
    private static final String Q_FACET = "&facetCol=";
    private static final String Q_PAGE = "&page=1&size=20";
    private static final String EMP_FILTER = "{\"employeeName\":{\"contains\":\"常州\"}}";
    @AfterEach
    void cleanupHqPayrollFixtures() {
        bopJdbc.update("delete from hros_sal_slip_batch where name like 'THF12-%'");
        bopJdbc.update("delete from hros_sal_payslip where employee_id in "
                + "(select id from hros_employee where emp_no like 'THF12-%')");
        bopJdbc.update("delete from hros_sal_pay_batch where name like 'THF12-%'");
        bopJdbc.update("delete from hros_sal_settlement where employee_id in "
                + "(select id from hros_employee where emp_no like 'THF12-%')");
        bopJdbc.update("delete from hros_sal_monthly where employee_id in "
                + "(select id from hros_employee where emp_no like 'THF12-%')");
        bopJdbc.update("delete from hros_sal_group where att_group_id in "
                + "(select id from hros_att_group where name like 'THF12-%')");
        bopJdbc.update("delete from hros_sal_archive where employee_id in "
                + "(select id from hros_employee where emp_no like 'THF12-%')");
        bopJdbc.update("delete from hros_sal_template where name like 'THF12-%'");
        bopJdbc.update("delete from hros_sal_item where name like 'THF12-%'");
        bopJdbc.update("delete from hros_att_group_member where employee_id in "
                + "(select id from hros_employee where emp_no like 'THF12-%')");
        bopJdbc.update("delete from hros_att_group where name like 'THF12-%'");
        bopJdbc.update("delete from hros_employee where emp_no like 'THF12-%'");
    }

    @Test
    @DisplayName("总部薪酬十大端点支持多列筛选、数值区间、三态排序与交叉分面")
    void hqEndpointsFilterSortAndFacets() {
        HqSeed s = seedHqFixtures();
        assertHqConfigAndArchive(s);
        assertHqMonthlyAndPost(s);
    }

    private void assertHqConfigAndArchive(HqSeed s) {
        String items = getUri(adminCookie, P_HQ + "/items?colFilters="
                + enc("{\"name\":{\"contains\":\"THF12-项目甲\"},\"sortOrder\":{\"min\":\"100\",\"max\":\"200\"}}"));
        assertThat(code(items)).isEqualTo(OK);
        assertThat(rowStrings(items, "$.data.rows", "name")).containsExactly("THF12-项目甲");
        assertThat(facetLabels(adminCookie, P_HQ + "/items/facets?facetCol=category"))
                .contains("应发", "扣项");

        String tpls = getUri(adminCookie, P_HQ + "/templates?colFilters="
                + enc("{\"name\":{\"contains\":\"THF12-模板\"}}"));
        assertThat(rowStrings(tpls, KEY_ROWS, "name")).containsExactly("THF12-模板");
        assertThat(facetLabels(adminCookie, P_HQ + "/templates/facets?facetCol=cols")).contains("THF12-项目甲");

        String archives = getUri(adminCookie, P_HQ + "/archives?colFilters="
                + enc("{\"employeeName\":{\"contains\":\"总部薪\"}}") + "&sortKey=currentTotal&sortDir=desc");
        assertThat(rowStrings(archives, KEY_ROWS, "employeeName")).containsExactly("总部薪乙", "总部薪甲");
        assertThat(facetLabels(adminCookie, P_HQ + "/archives/facets?facetCol=employeeName"))
                .contains("总部薪甲", "总部薪乙");

        String grid = getUri(adminCookie, P_HQ + "/archive-grid?groupId=" + s.salGroupId
                + "&year=2026&month=4&colFilters="
                + enc("{\"" + s.itemAId + "\":{\"min\":\"7000\",\"max\":\"9000\"}}"));
        assertThat(rowStrings(grid, KEY_ROWS, "employeeName")).containsExactly("总部薪乙");
        assertThat(code(getUri(adminCookie, P_HQ + "/archive-grid/facets?groupId=" + s.salGroupId
                + "&year=2026&month=4&facetCol=" + s.itemAId)))
                .isEqualTo(OK);
    }

    private void assertHqMonthlyAndPost(HqSeed s) {
        String baseQ = "?groupId=" + s.salGroupId + "&year=2026&month=4";
        String mFilter = enc("{\"employeeName\":{\"contains\":\"总部薪\"},\"grossAmount\":{\"min\":\"7500\"}}");
        String monthlies = getUri(adminCookie, P_HQ + "/monthlies" + baseQ + "&colFilters=" + mFilter);
        assertThat(rowStrings(monthlies, KEY_ROWS, "employeeName")).containsExactly("总部薪乙");
        assertThat(facetLabels(adminCookie, P_HQ + "/monthlies/facets" + baseQ
                + Q_FACET + "employeeName&colFilters=" + enc("{\"status\":{\"values\":[\"1\"]}}")))
                .contains("总部薪甲", "总部薪乙");

        String mGrid = getUri(adminCookie, P_HQ + "/monthly-grid" + baseQ + "&colFilters="
                + enc("{\"col_" + s.itemAId + "\":{\"min\":\"4000\",\"max\":\"6000\"}}"));
        assertThat(rowStrings(mGrid, "$.data.rows", "employeeName")).containsExactly("总部薪甲");
        assertThat(code(getUri(adminCookie, P_HQ + "/monthly-grid/facets" + baseQ + "&facetCol=status")))
                .isEqualTo(OK);

        String settle = getUri(adminCookie, P_HQ + "/settlements?colFilters="
                + enc("{\"employeeName\":{\"contains\":\"总部薪\"},\"totalAmount\":{\"min\":\"2000\"}}"));
        assertThat(rowStrings(settle, KEY_ROWS, "employeeName")).containsExactly("总部薪乙");
        assertThat(facetLabels(adminCookie, P_HQ + "/settlements/facets?facetCol=employeeName")).contains("总部薪乙");

        String pays = getUri(adminCookie, P_HQ + "/pay-batches?colFilters="
                + enc("{\"name\":{\"contains\":\"THF12-\"},\"totalNet\":{\"min\":\"1000\"}}"));
        assertThat(rowStrings(pays, KEY_ROWS, "name")).containsExactly("THF12-发薪批");
        assertThat(facetLabels(adminCookie, P_HQ + "/pay-batches/facets?facetCol=status")).isNotEmpty();

        String slips = getUri(adminCookie, P_HQ + "/slip-batches?colFilters="
                + enc("{\"name\":{\"contains\":\"THF12-\"},\"slipCount\":{\"min\":\"2\",\"max\":\"5\"}}"));
        assertThat(rowStrings(slips, KEY_ROWS, "name")).containsExactly("THF12-工资条批");
        assertThat(facetLabels(adminCookie, P_HQ + "/slip-batches/facets?facetCol=name")).contains("THF12-工资条批");

        String logs = getUri(adminCookie, P_HQ + "/op-logs?colFilters="
                + enc("{\"target\":{\"contains\":\"" + s.opTarget + "\"}}"));
        assertThat(rowStrings(logs, KEY_ROWS, "target")).containsExactly(s.opTarget);
        assertThat(facetLabels(adminCookie, P_HQ + "/op-logs/facets?facetCol=target&facetKw=" + enc(s.opTarget)))
                .contains(s.opTarget);
    }

    @Test
    @DisplayName("基地薪酬十大端点支持表头筛选、排序与交叉分面")
    void baseEndpointsFilterSortAndFacets() {
        toggleOperating(baseA, true);
        BaseSeed b = seedBaseFixtures();
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/items" + Q_BASE + baseA
                + "&colFilters=" + enc("{\"name\":{\"contains\":\"基本工资\"}}")))).isEqualTo(OK);
        assertThat(facetLabels(cookiePayrollA, P_BASE + "/items/facets" + Q_BASE + baseA
                + Q_FACET + "name")).contains("基本工资");
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/templates" + Q_BASE + baseA
                + "&colFilters=" + enc("{\"colCount\":{\"min\":\"1\"}}")))).isEqualTo(OK);
        assertThat(facetLabels(cookiePayrollA, P_BASE + "/templates/facets" + Q_BASE + baseA
                + Q_FACET + "name")).contains("基地标准月度工资表");

        String arch = getUri(cookiePayrollA, P_BASE + "/archives" + Q_BASE + baseA
                + Q_PAGE + "&colFilters=" + enc(EMP_FILTER));
        assertThat(rowStrings(arch, KEY_ROWS, "employeeName")).containsExactly("常州甲", "常州乙");
        assertThat(facetLabels(cookiePayrollA, P_BASE + "/archives/facets" + Q_BASE + baseA
                + Q_FACET + "deptName")).contains("常州质检分组");

        String mq = Q_BASE + baseA + "&groupId=" + b.salGroupId + "&year=2026&month=4";
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/archive-grid" + mq + Q_PAGE
                + "&colFilters=" + enc(EMP_FILTER)))).isEqualTo(OK);
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/archive-grid/facets" + mq
                + Q_FACET + "employeeName"))).isEqualTo(OK);
        String mon = getUri(cookiePayrollA, P_BASE + "/monthlies" + mq + Q_PAGE
                + "&colFilters=" + enc("{\"netAmount\":{\"min\":\"4000\",\"max\":\"9000\"}}"));
        assertThat(rowStrings(mon, KEY_ROWS, "employeeName")).containsExactly("常州甲");
        assertThat(facetLabels(cookiePayrollA, P_BASE + "/monthlies/facets" + mq
                + Q_FACET + "employeeName")).contains("常州甲");
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/monthly-grid" + mq
                + "&colFilters=" + enc(EMP_FILTER)))).isEqualTo(OK);
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/monthly-grid/facets" + mq
                + Q_FACET + "employeeName"))).isEqualTo(OK);
        assertBaseBatchesAndPerf();
    }

    private void assertBaseBatchesAndPerf() {
        assertThat(rowStrings(getUri(cookiePayrollA, P_BASE + "/pay-batches" + Q_BASE + baseA + Q_PAGE
                + "&colFilters=" + enc("{\"period\":{\"dateMode\":\"month\",\"values\":[\"2026-04\"]}}")),
                KEY_ROWS, "name")).containsExactly("基地发薪批A");
        assertThat(facetLabels(cookiePayrollA, P_BASE + "/pay-batches/facets" + Q_BASE + baseA
                + Q_FACET + "name")).contains("基地发薪批A");
        assertThat(rowStrings(getUri(cookiePayrollA, P_BASE + "/slip-batches" + Q_BASE + baseA + Q_PAGE
                + "&colFilters=" + enc("{\"name\":{\"contains\":\"工资条A\"}}")), KEY_ROWS, "name"))
                .containsExactly("基地工资条A");
        assertThat(facetLabels(cookiePayrollA, P_BASE + "/slip-batches/facets" + Q_BASE + baseA
                + Q_FACET + "name")).contains("基地工资条A");
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/op-logs" + Q_BASE + baseA + Q_PAGE
                + "&colFilters=" + enc("{\"target\":{\"contains\":\"基地目标A\"}}")))).isEqualTo(OK);
        assertThat(facetLabels(cookiePayrollA, P_BASE + "/op-logs/facets" + Q_BASE + baseA
                + Q_FACET + "target")).contains("基地目标A");
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/perf-rules" + Q_BASE + baseA + Q_PAGE
                + "&colFilters=" + enc("{\"configured\":{\"contains\":\"未配置\"}}")))).isEqualTo(OK);
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/perf-rules/facets" + Q_BASE + baseA
                + Q_FACET + "configured"))).isEqualTo(OK);
    }

    @Test
    @DisplayName("总部与基地表头筛选非法列、注入名、非法排序和缺参均被 fail-closed 拦截")
    void rejectsMalformedOrDisallowedFilterParams() {
        toggleOperating(baseA, true);
        assertThat(code(getUri(adminCookie, P_HQ + "/items?colFilters=" + enc("{bad-json"))))
                .isEqualTo("TF-1001");
        assertThat(code(getUri(adminCookie, P_HQ + "/archives?colFilters="
                + enc("{\"nonExistCol\":{\"values\":[\"1\"]}}")))).isEqualTo("TF-1002");
        assertThat(code(getUri(adminCookie, P_HQ + "/settlements?sortKey=id;drop&sortDir=asc")))
                .isEqualTo("TF-1002");
        assertThat(code(getUri(adminCookie, P_HQ + "/pay-batches?sortKey=name&sortDir=sideways")))
                .isEqualTo("TF-1004");
        assertThat(code(getUri(adminCookie, P_HQ + "/op-logs/facets"))).isEqualTo("TF-1006");
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/perf-rules/facets" + Q_BASE + baseA
                + Q_FACET + "bad_col"))).isEqualTo("TF-1002");
        assertThat(code(getUri(cookiePayrollA, P_BASE + "/archives/facets" + Q_BASE + baseA)))
                .isEqualTo("TF-1006");
    }

    private HqSeed seedHqFixtures() {
        long itemA = insertSalItem(0, null, "THF12-项目甲", 1, 120);
        long itemB = insertSalItem(0, null, "THF12-项目乙", 2, 130);
        long tplId = bopJdbc.queryForObject("insert into hros_sal_template (name, item_ids, zone)"
                + " values (?, ?::jsonb, 0) returning id", Long.class, "THF12-模板", "[" + itemA + "," + itemB + "]");
        long e1 = insertEmp(null, "THF12-E1", "总部薪甲", DEPT_HQ, false);
        long e2 = insertEmp(null, "THF12-E2", "总部薪乙", DEPT_HQ, false);
        bopJdbc.update("insert into hros_sal_archive (employee_id, enable_date, item_values, source, zone)"
                + " values (?, '2026-04-01', ?::jsonb, 1, 0), (?, '2026-04-01', ?::jsonb, 1, 0)",
                e1, "[{\"itemId\":" + itemA + ",\"amount\":5000}]",
                e2, "[{\"itemId\":" + itemA + ",\"amount\":8000}]");
        long sgId = insertAttAndSalGroup(0, null, "THF12-考勤组", List.of(e1, e2), tplId);
        bopJdbc.update("insert into hros_sal_monthly (employee_id, group_id, template_id, stat_year, stat_month,"
                + " gross_amount, tax_amount, net_amount, item_values, status, zone) values"
                + " (?, ?, ?, 2026, 4, 5000, 100, 4900, ?::jsonb, 1, 0),"
                + " (?, ?, ?, 2026, 4, 8000, 200, 7800, ?::jsonb, 1, 0)",
                e1, sgId, tplId, "[{\"itemId\":" + itemA + ",\"amount\":5000}]",
                e2, sgId, tplId, "[{\"itemId\":" + itemA + ",\"amount\":8000}]");
        bopJdbc.update("insert into hros_sal_settlement (employee_id, leave_date, settlement_date, total_amount, zone)"
                + " values (?, '2026-04-10', '2026-04-20', 3200, 0)", e2);
        long pbId = bopJdbc.queryForObject("insert into hros_sal_pay_batch (name, stat_year, stat_month, pay_date,"
                + " status, zone) values ('THF12-发薪批', 2026, 4, '2026-04-25', 1, 0) returning id", Long.class);
        bopJdbc.update("insert into hros_sal_payslip (employee_id, stat_year, stat_month, batch_id, net_pay, zone)"
                + " values (?, 2026, 4, ?, 7800, 0)", e2, pbId);
        bopJdbc.update("insert into hros_sal_slip_batch (name, stat_year, stat_month, status, slip_count, zone)"
                + " values ('THF12-工资条批', 2026, 4, 1, 3, 0)");
        String opTarget = "THF12-目标-" + System.nanoTime();
        bopJdbc.update("insert into hros_sal_op_log (module, action, target, detail, operator_id, operator_name, zone)"
                + " values (4, 1, ?, '说明', 1, '管理员', 0)", opTarget);
        return new HqSeed(itemA, sgId, opTarget);
    }

    private BaseSeed seedBaseFixtures() {
        Long baseItemId = bopJdbc.queryForObject("select id from hros_sal_item where zone = 2 and base_id = ?"
                + " and name = '基本工资' limit 1", Long.class, baseA);
        Long tplId = bopJdbc.queryForObject("select id from hros_sal_template where zone = 2 and base_id = ?"
                + " order by id limit 1", Long.class, baseA);
        long sgId = insertAttAndSalGroup(2, baseA, "BOP-ATT-THF12", List.of(empA1Id, empA2Id), tplId);
        bopJdbc.update("insert into hros_sal_archive (employee_id, enable_date, item_values, source, zone, base_id)"
                + " values (?, '2026-04-01', ?::jsonb, 1, 2, ?), (?, '2026-04-01', ?::jsonb, 1, 2, ?)",
                empA1Id, "[{\"itemId\":" + baseItemId + ",\"amount\":5200}]", baseA,
                empA2Id, "[{\"itemId\":" + baseItemId + ",\"amount\":6400}]", baseA);
        bopJdbc.update("insert into hros_sal_monthly (employee_id, group_id, template_id, stat_year, stat_month,"
                + " gross_amount, tax_amount, net_amount, item_values, status, zone, base_id) values"
                + " (?, ?, ?, 2026, 4, 5200, 100, 5100, ?::jsonb, 1, 2, ?)",
                empA1Id, sgId, tplId, "[{\"itemId\":" + baseItemId + ",\"amount\":5200}]", baseA);
        long pbId = bopJdbc.queryForObject("insert into hros_sal_pay_batch (name, stat_year, stat_month, pay_date,"
                + " status, zone, base_id) values ('基地发薪批A', 2026, 4, '2026-04-28', 1, 2, ?) returning id",
                Long.class, baseA);
        bopJdbc.update("insert into hros_sal_payslip (employee_id, stat_year, stat_month, batch_id, net_pay, zone,"
                + " base_id) values (?, 2026, 4, ?, 5100, 2, ?)", empA1Id, pbId, baseA);
        bopJdbc.update("insert into hros_sal_slip_batch (name, stat_year, stat_month, status, slip_count, zone,"
                + " base_id) values ('基地工资条A', 2026, 4, 1, 2, 2, ?)", baseA);
        bopJdbc.update("insert into hros_sal_op_log (module, action, target, detail, operator_id, operator_name,"
                + " zone, base_id) values (1, 1, '基地目标A', '详情', 1, '操作员', 2, ?)", baseA);
        return new BaseSeed(sgId);
    }

    private long insertSalItem(int zone, Long baseId, String name, int category, int sortOrder) {
        return bopJdbc.queryForObject("insert into hros_sal_item (name, category, include_gross,"
                + " taxable, include_net, include_cost, sort_order, default_amount, enabled, zone, base_id)"
                + " values (?, ?, true, true, true, false, ?, 0, true, ?, ?) returning id",
                Long.class, name, category, sortOrder, zone, baseId);
    }

    private long insertAttAndSalGroup(int zone, Long baseId, String name, List<Long> empIds, long tplId) {
        long attId = bopJdbc.queryForObject("insert into hros_att_group (name, workdays, attendance_type,"
                + " enabled, base_id) values (?, 31, 1, true, ?) returning id", Long.class, name, baseId);
        for (Long empId : empIds) {
            bopJdbc.update("insert into hros_att_group_member (group_id, employee_id) values (?, ?)", attId, empId);
        }
        return bopJdbc.queryForObject("insert into hros_sal_group (att_group_id, pay_day, template_id,"
                + " zone, base_id) values (?, 15, ?, ?, ?) returning id",
                Long.class, attId, tplId, zone, baseId);
    }

    private String getUri(String sessionCookie, String pathAndQuery) {
        return rest.exchange(URI.create(pathAndQuery), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(sessionCookie)), String.class).getBody();
    }

    private List<String> facetLabels(String sessionCookie, String url) {
        return JsonPath.read(getUri(sessionCookie, url), KEY_FACET_ITEMS + "[*].label");
    }

    private static List<String> rowStrings(String json, String arrayPath, String field) {
        List<Map<String, Object>> list = JsonPath.read(json, arrayPath);
        return list.stream().map(m -> String.valueOf(m.get(field))).toList();
    }

    private static String enc(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8);
    }

    private record HqSeed(long itemAId, long salGroupId, String opTarget) { }
    private record BaseSeed(long salGroupId) { }
}
