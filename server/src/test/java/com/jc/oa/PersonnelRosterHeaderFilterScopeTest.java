package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 花名册列表、交叉分面与导出的组织数据域安全隔离测试:
 * 受限部门账号查询 /roster、/roster/facets 与 /employee/roster/export 同范围隔离,
 * 绝不暴露其他部门员工与计数。
 */
@Tag("data-safety")
class PersonnelRosterHeaderFilterScopeTest extends PersonnelFlowTestSupport {

    private static final String DEPT_USER = "dscope-roster-thf";
    private static final String ROLE_KEY = "dscope_hr_thf";
    private static final String DS_PASSWORD = "Dscope123";

    @BeforeEach
    @AfterEach
    void purgeScopeAccounts() {
        jdbc.update("delete from sys_user_scope_node where user_id in "
                + "(select id from sys_user where username like 'dscope-%')");
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key = ?)", ROLE_KEY);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = ?)", ROLE_KEY);
        jdbc.update("delete from sys_role where role_key = ?", ROLE_KEY);
        jdbc.update("delete from sys_user where username like 'dscope-%'");
    }

    @Test
    @DisplayName("部门受限账号的列表、分面计数与导出严格同范围隔离, 隐藏技术部员工")
    void restrictedDeptSessionSharesExactScopeAcrossListFacetsAndExport() throws Exception {
        long userId = deptScopedUser();
        grantHrEditRole(userId);
        long mktEmp = onboard("FLOW-THFS-M1", "市场可见员", 0, LocalDate.of(2026, 2, 1));
        jdbc.update("update hros_employee set department_id = ?, position_id = ? where id = ?",
                deptMkt, posMkt, mktEmp);
        onboard("FLOW-THFS-T1", "技术隐藏员", 0, LocalDate.of(2026, 2, 1));

        authSession(DEPT_USER, DS_PASSWORD);
        String listJson = get("/api/personnel/roster?page=1&size=100");
        assertThat(code(listJson)).isEqualTo("OK");
        long listTotal = Long.parseLong(String.valueOf(
                JsonPath.parse(listJson).read("$.data.rows.total", Object.class)));
        List<String> visibleNos = rows(listJson).stream()
                .map(r -> String.valueOf(r.get("empNo"))).toList();
        assertThat(visibleNos).contains("FLOW-THFS-M1").doesNotContain("FLOW-THFS-T1");

        String deptFacet = get("/api/personnel/roster/facets?facetCol=department");
        assertThat(code(deptFacet)).isEqualTo("OK");
        List<Map<String, Object>> items = facetItems(deptFacet);
        int facetCountSum = items.stream()
                .mapToInt(m -> ((Number) m.get("count")).intValue()).sum();
        assertThat((long) facetCountSum).isEqualTo(listTotal);
        assertThat(items).extracting(m -> String.valueOf(m.get("value")))
                .contains(String.valueOf(deptMkt))
                .doesNotContain(String.valueOf(deptTech));

        String nameFacet = get("/api/personnel/roster/facets?facetCol=empName&facetKw=技术隐藏员");
        assertThat(code(nameFacet)).isEqualTo("OK");
        assertThat(facetItems(nameFacet)).isEmpty();

        List<String> exportedNames = exportEmployeeNames();
        assertThat(exportedNames).contains("市场可见员").doesNotContain("技术隐藏员");
    }

    private List<String> exportEmployeeNames() throws Exception {
        String exportResp = post("/api/personnel/employee/roster/export", Map.of());
        assertThat(code(exportResp)).isEqualTo("OK");
        String url = dataValue(exportResp, "url");
        ResponseEntity<byte[]> file = rest.exchange(URI.create(url), HttpMethod.POST,
                new HttpEntity<>(cookieHeader(cookie)), byte[].class);
        assertThat(file.getStatusCode().value()).isEqualTo(200);
        List<String> names = new ArrayList<>();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(file.getBody()))) {
            Sheet sheet = wb.getSheetAt(0);
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row != null && row.getCell(0) != null) {
                    names.add(row.getCell(0).getStringCellValue());
                }
            }
        }
        return names;
    }

    private long deptScopedUser() {
        long userId = ensureUser(DEPT_USER, "花名册域测", DS_PASSWORD);
        jdbc.update("update sys_user set data_scope = ? where id = ?",
                OrgScopeConstants.SCOPE_DEPT, userId);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values ('FLOW-DS-THF', '域测本档', 1, ?, ?, 2,
                    now(), now(), false)
                """, deptMkt, userId);
        return userId;
    }

    private void grantHrEditRole(long userId) {
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values ('花名册域测角色', ?, 998, 1, 0, false)", ROLE_KEY);
        Long roleId = idOf("select id from sys_role where role_key = '" + ROLE_KEY + "'");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.role', ?, '{"base":"hr","points":["act:personnel.employee.edit"]}'::jsonb)
                """, roleId);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> facetItems(String json) {
        return JsonPath.parse(json).read("$.data.rows.items", List.class);
    }
}
