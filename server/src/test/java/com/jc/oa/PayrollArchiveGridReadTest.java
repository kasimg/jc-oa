package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基准值表格读口/导出/数据范围 (2026-11-27 基准表格刀; 方案 §2.1、§2.6、D2、D4、D35、D41):
 * 行 = 组内在册 ∩ 数据范围, 列 = 模板内固定值基准值项, 统一金额回退带 unified, 月单锁定标志;
 * CSV 全量行不受分页; 数据范围外员工改格 SAL-1097, 受限账号表格/导出只见范围内成员。
 */
class PayrollArchiveGridReadTest extends PayrollArchiveGridTestSupport {

    @Test
    @DisplayName("表格读: 行=组内在册成员, 列=固定值基准值项, 统一金额回退 unified, 月单锁定标志")
    void gridReadsMembersBaseColumnsUnifiedFallbackAndLock() {
        // 上一条 4 月版本 (≤5 月 1 号) 供格取值; 未来 12 月版本不参与 5 月显示
        assertThat(code(cellAs(adminSession, empFirst, YEAR, MONTH - 1, itemA, "7000"))).isEqualTo("OK");
        String resp = gridAs(adminSession, groupId, YEAR, MONTH, 1, 50);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertRowsAndColumns(resp);
        assertCells(resp);
        assertCsvFullRowsRegardlessOfPaging();
        assertMonthLocked();
    }

    private void assertRowsAndColumns(String resp) {
        List<Map<String, Object>> rows = JsonPath.read(resp, "$.data.rows.rows");
        assertThat(rows).hasSize(2);
        assertThat(rows).extracting(r -> longOf(r.get("employeeId"))).containsExactly(empFirst, empSecond);
        assertThat(rows).extracting(r -> r.get("employeeName")).containsExactly("网格甲", "网格乙");
        List<Map<String, Object>> columns = JsonPath.read(resp, "$.data.columns");
        assertThat(columns).extracting(c -> c.get("itemName")).containsExactly(ITEM_A, ITEM_B);
        assertThat(columns).extracting(c -> longOf(c.get("itemId"))).containsExactly(itemA, itemB);
        assertThat(JsonPath.<Boolean>read(resp, "$.data.monthLocked")).isFalse();
    }

    private void assertCells(String resp) {
        List<Map<String, Object>> rows = JsonPath.read(resp, "$.data.rows.rows");
        Map<String, Object> rowFirst = rowOf(rows, empFirst);
        assertThat(cellAmount(rowFirst, itemA)).isEqualByComparingTo("7000");
        assertThat(cellUnified(rowFirst, itemA)).isFalse();
        assertThat(cellAmount(rowFirst, itemB)).isEqualByComparingTo("500");
        assertThat(cellUnified(rowFirst, itemB)).isTrue();
        Map<String, Object> rowSecond = rowOf(rows, empSecond);
        assertThat(cellAmount(rowSecond, itemA)).isEqualByComparingTo("8000");
        assertThat(cellUnified(rowSecond, itemA)).isTrue();
        assertThat(cellAmount(rowSecond, itemB)).isEqualByComparingTo("500");
        assertThat(cellUnified(rowSecond, itemB)).isTrue();
    }

    private void assertCsvFullRowsRegardlessOfPaging() {
        String paged = gridAs(adminSession, groupId, YEAR, MONTH, 1, 1);
        assertThat(code(paged)).isEqualTo("OK");
        assertThat(JsonPath.<List<Map<String, Object>>>read(paged, "$.data.rows.rows")).hasSize(1);
        String csv = JsonPath.read(paged, "$.data.csvText");
        assertThat(csv.split("\n")).hasSize(3);
        assertThat(csv).contains("员工ID", "员工", ITEM_A, ITEM_B, "网格甲", "网格乙",
                String.valueOf(empFirst), String.valueOf(empSecond), "7000", "8000");
        assertThat(csv).doesNotContain(ITEM_MONTHLY, ITEM_NON_FIXED);
    }

    private void assertMonthLocked() {
        jdbc.update("insert into hros_sal_monthly (employee_id, stat_year, stat_month, group_id, "
                + "template_id, status) values (?, ?, ?, ?, ?, 3)", empFirst, YEAR, MONTH, groupId, templateId);
        String locked = gridAs(adminSession, groupId, YEAR, MONTH, 1, 50);
        assertThat(JsonPath.<Boolean>read(locked, "$.data.monthLocked")).isTrue();
        // 锁定只提示不拦保存 (D35)
        assertThat(code(cellAs(adminSession, empSecond, YEAR, MONTH, itemA, "8500"))).isEqualTo("OK");
    }

    @Test
    @DisplayName("数据范围: 范围外员工直接调 cell 拒 SAL-1097; 受限账号表格/导出只见范围内成员")
    void restrictedOperatorCannotWriteOrSeeOutsideScope() {
        String denied = cellAs(restrictedSession, empFirst, YEAR, MONTH, itemA, "9000");
        assertThat(code(denied)).as(denied).isEqualTo("SAL-1097");
        assertThat(validVersions(empFirst)).isZero();

        String grid = gridAs(restrictedSession, groupId, YEAR, MONTH, 1, 50);
        assertThat(code(grid)).as(grid).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.read(grid, "$.data.rows.rows");
        assertThat(rows).extracting(r -> longOf(r.get("employeeId"))).containsExactly(empSecond);
        String csv = JsonPath.read(grid, "$.data.csvText");
        assertThat(csv).contains("网格乙").doesNotContain("网格甲", "网格离");

        assertThat(code(cellAs(restrictedSession, empSecond, YEAR, MONTH, itemA, "9000"))).isEqualTo("OK");
        assertThat(validVersions(empSecond)).isEqualTo(1);
    }

    @Test
    @DisplayName("人员筛选: keyword 姓名模糊只留命中行, CSV 同含; 无命中 0 行 total 0")
    void gridFiltersByKeyword() {
        String hit = gridFilteredAs(adminSession, groupId, YEAR, MONTH, 1, 50, "甲", null);
        assertThat(code(hit)).as(hit).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.read(hit, "$.data.rows.rows");
        assertThat(rows).extracting(r -> r.get("employeeName")).containsExactly("网格甲");
        assertThat(totalOf(hit)).isEqualTo(1);
        String csv = JsonPath.read(hit, "$.data.csvText");
        assertThat(csv).contains("网格甲").doesNotContain("网格乙", "网格离");

        String miss = gridFilteredAs(adminSession, groupId, YEAR, MONTH, 1, 50, "无此人", null);
        assertThat(code(miss)).as(miss).isEqualTo("OK");
        assertThat(JsonPath.<List<Map<String, Object>>>read(miss, "$.data.rows.rows")).isEmpty();
        assertThat(totalOf(miss)).isZero();
    }

    @Test
    @DisplayName("人员筛选: departmentId 只认员工直接所属部门, 子部门的人不出现")
    void gridFiltersByDirectDepartmentOnly() {
        long baseOps = idOf("select id from hros_department where serial_no = 'SEED-BASEOPS' "
                + "and deleted = false");
        long childDept = idOf("select id from hros_department where serial_no = 'SEED-CZ' "
                + "and deleted = false");
        long parent = onboardIn("FLOW-AGR-D1", "筛选父部员", baseOps);
        long child = onboardIn("FLOW-AGR-D2", "筛选子部员", childDept);
        bindMembers(groupId, List.of(parent, child));

        String resp = gridFilteredAs(adminSession, groupId, YEAR, MONTH, 1, 50, null, baseOps);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.read(resp, "$.data.rows.rows");
        assertThat(rows).extracting(r -> longOf(r.get("employeeId"))).containsExactly(parent);
        assertThat(totalOf(resp)).isEqualTo(1);
        assertThat(JsonPath.<String>read(resp, "$.data.csvText"))
                .contains("筛选父部员").doesNotContain("筛选子部员");
    }

    @Test
    @DisplayName("人员筛选: keyword 与 departmentId 同给取交集; 都不给 total 与不带参数一致")
    void gridFiltersByKeywordAndDepartmentIntersection() {
        long baseOps = idOf("select id from hros_department where serial_no = 'SEED-BASEOPS' "
                + "and deleted = false");
        long parent = onboardIn("FLOW-AGR-D3", "筛选父部员", baseOps);
        long child = onboardIn("FLOW-AGR-D4", "筛选子部员", deptTech);
        bindMembers(groupId, List.of(parent, child));

        String keywordOnly = gridFilteredAs(adminSession, groupId, YEAR, MONTH, 1, 50, "筛选", null);
        assertThat(code(keywordOnly)).as(keywordOnly).isEqualTo("OK");
        assertThat(JsonPath.<List<Map<String, Object>>>read(keywordOnly, "$.data.rows.rows")).hasSize(2);

        String both = gridFilteredAs(adminSession, groupId, YEAR, MONTH, 1, 50, "筛选", baseOps);
        assertThat(code(both)).as(both).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.read(both, "$.data.rows.rows");
        assertThat(rows).extracting(r -> longOf(r.get("employeeId"))).containsExactly(parent);
        assertThat(totalOf(both)).isEqualTo(1);

        String plain = gridAs(adminSession, groupId, YEAR, MONTH, 1, 50);
        String unfiltered = gridFilteredAs(adminSession, groupId, YEAR, MONTH, 1, 50, null, null);
        assertThat(totalOf(unfiltered)).isEqualTo(totalOf(plain));
        assertThat(JsonPath.<List<Map<String, Object>>>read(unfiltered, "$.data.rows.rows"))
                .containsExactlyElementsOf(JsonPath.<List<Map<String, Object>>>read(plain,
                        "$.data.rows.rows"));
    }

    // ---- 表读辅助 ----

    private String gridAs(String session, long group, int year, int month, int page, int size) {
        cookie = session;
        return get("/api/payroll/archive-grid?groupId=" + group + "&year=" + year + "&month=" + month
                + "&page=" + page + "&size=" + size);
    }

    /** 带人员筛选的表读 (keyword/departmentId 传 null = 不拼该参数) */
    private String gridFilteredAs(String session, long group, int year, int month, int page, int size,
            String keyword, Long departmentId) {
        cookie = session;
        String query = "/api/payroll/archive-grid?groupId=" + group + "&year=" + year + "&month=" + month
                + "&page=" + page + "&size=" + size;
        if (keyword != null) {
            query = query + "&keyword=" + keyword;
        }
        if (departmentId != null) {
            query = query + "&departmentId=" + departmentId;
        }
        return get(query);
    }

    private static int totalOf(String json) {
        return JsonPath.parse(json).read("$.data.rows.total", Integer.class);
    }

    private static Map<String, Object> rowOf(List<Map<String, Object>> rows, long employeeId) {
        return rows.stream().filter(r -> longOf(r.get("employeeId")) == employeeId)
                .findFirst().orElseThrow();
    }

    /** JSON 里的 id 在本仓序列化为字符串 (Long 防 JS 精度), 统一折 long 比较 */
    private static long longOf(Object value) {
        return Long.parseLong(String.valueOf(value));
    }

    private static Map<String, Object> cellOf(Map<String, Object> row, long itemId) {
        List<Map<String, Object>> cells = (List<Map<String, Object>>) row.get("cells");
        return cells.stream().filter(c -> longOf(c.get("itemId")) == itemId).findFirst().orElseThrow();
    }

    private static BigDecimal cellAmount(Map<String, Object> row, long itemId) {
        Object amount = cellOf(row, itemId).get("amount");
        return amount == null ? null : new BigDecimal(String.valueOf(amount));
    }

    private static boolean cellUnified(Map<String, Object> row, long itemId) {
        return Boolean.TRUE.equals(cellOf(row, itemId).get("unified"));
    }
}