package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.hros.org.OrgExcelConstants;
import com.jc.oa.hros.org.util.OrgExcelSheetUtils;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 组织 4b 段集成测试: 部门/岗位 xlsx 导出与下载、两步导入 (部分成功 + 错误 Excel)、
 * 部门直属员工读面 (只出在职) 与批量调动 (领域事件改挂 + 六类拒绝)。
 * 测试库只跑 Flyway; 夹具走 94xx 段自建自清, 种子部门 SEED-TECH / SEED-MKT 只读。
 */
class OrgExcelEmployeeChainTest extends OrgExcelTestSupport {

    /** 导出 → 受控 url → 二进制下载: 两张表头逐列钉死, 部门种子行在表内 */
    @Test
    void exportAndDownloadRoundTrip() {
        List<List<String>> dept = readXlsx(download(exportUrl("/api/org/department/export")));
        assertThat(dept.get(0)).containsExactly(OrgExcelConstants.DEPT_HEADERS);
        assertThat(dept).anyMatch(row -> row.contains("技术部"));

        List<List<String>> position = readXlsx(download(exportUrl("/api/org/position/export")));
        assertThat(position.get(0)).containsExactly(OrgExcelConstants.POSITION_HEADERS);
    }

    /** 部门导入新增: 好行照进/坏行逐行报错/错误 Excel 可下载; 缺名称列整批拒 */
    @Test
    void departmentImportAddsGoodRowsAndReportsBadRows() {
        String filePath = upload(OrgExcelSheetUtils.write(OrgExcelConstants.SHEET_DEPT,
                new String[]{"部门名称", "组织编码", "上级部门", "组织类型", "备注"}, List.of(
                        List.of("导入冒烟部甲", "IMP-A", "技术部", "部门", "新增备注"),
                        List.of("导入冒烟部乙", "IMP-B", "查无上级部", "部门", ""),
                        List.of("导入冒烟部丙", "IMP-C", "技术部", "查无类型", ""),
                        List.of("", "IMP-D", "技术部", "部门", "缺名称"))), "部门导入.xlsx");
        JsonNode data = json(post(DEPT_IMPORT, Map.of("filePath", filePath))).path("data");
        assertThat(data.path("success").asInt()).isEqualTo(1);
        assertThat(data.path("errorCount").asInt()).isEqualTo(3);

        List<List<String>> errors = readXlsx(download(data.path("errorExcelUrl").asText()));
        assertThat(errors.get(0)).containsExactly(OrgExcelConstants.ERROR_HEADERS);
        assertThat(errors).hasSize(4);
        assertThat(errors.get(1).get(0)).isEqualTo("3");
        assertThat(errors.get(1).get(1)).contains("查无上级部");
        assertThat(errors.get(2).get(1)).contains("查无类型");
        assertThat(errors.get(3).get(1)).contains("部门名称为必填");

        assertThat(jdbc.queryForObject("""
                select count(*) from hros_department c join hros_department p on p.id = c.parent_id
                where c.serial_no = 'IMP-A' and p.serial_no = 'SEED-TECH' and c.deleted = false
                """, Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select category from hros_department "
                + "where serial_no = 'IMP-A' and deleted = false", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from hros_department "
                + "where serial_no like 'IMP-%' and deleted = false", Long.class)).isEqualTo(1L);

        String noName = upload(OrgExcelSheetUtils.write(OrgExcelConstants.SHEET_DEPT,
                new String[]{"备注"}, List.of(List.of("x"))), "缺名称列.xlsx");
        assertThat(code(post(DEPT_IMPORT, Map.of("filePath", noName)))).isEqualTo("ORG-1096");
    }

    /** 部门导入更新: 按组织编码定位, 空名称保留原值, 备注更新 */
    @Test
    void departmentUpdateLocatesBySerialNoAndKeepsBlankName() {
        insertDepartment(9470L, null, "导入冒烟部丁", 2);
        jdbc.update("update hros_department set serial_no = 'IMP-U' where id = 9470");
        String updatePath = upload(OrgExcelSheetUtils.write(OrgExcelConstants.SHEET_DEPT,
                new String[]{"组织编码", "部门名称", "备注"},
                List.of(List.of("IMP-U", "", "更新后的备注"))), "部门更新.xlsx");
        JsonNode updated = json(post(DEPT_IMPORT_UPDATE, Map.of("filePath", updatePath))).path("data");
        assertThat(updated.path("success").asInt()).isEqualTo(1);
        Map<String, Object> after = jdbc.queryForMap("select name, remark from hros_department "
                + "where serial_no = 'IMP-U' and deleted = false");
        assertThat(after.get("name")).isEqualTo("导入冒烟部丁");
        assertThat(after.get("remark")).isEqualTo("更新后的备注");
    }

    /** 岗位导入新增 + 按编号更新: 空单元格保留原值 (名称), 标记列落库, 导出含新行 */
    @Test
    void positionImportAddsAndUpdatesByNumber() {
        String addPath = upload(OrgExcelSheetUtils.write(OrgExcelConstants.SHEET_POSITION,
                new String[]{"岗位名称", "岗位编号", "所属部门", "是否管理岗", "备注"}, List.of(
                        List.of("导入冒烟岗甲", "IMP-P-1", "技术部", "是", "新增备注"),
                        List.of("导入冒烟岗乙", "IMP-P-2", "查无部门", "否", ""))), "岗位导入.xlsx");
        JsonNode added = json(post(POS_IMPORT, Map.of("filePath", addPath))).path("data");
        assertThat(added.path("success").asInt()).isEqualTo(1);
        assertThat(added.path("errorCount").asInt()).isEqualTo(1);
        assertThat(readXlsx(download(added.path("errorExcelUrl").asText())).get(1).get(1))
                .contains("查无部门");

        Map<String, Object> created = jdbc.queryForMap("select name, is_management, remark, status "
                + "from hros_position where job_title_number = 'IMP-P-1' and deleted = false");
        assertThat(created.get("name")).isEqualTo("导入冒烟岗甲");
        assertThat(created.get("is_management")).isEqualTo(Boolean.TRUE);
        assertThat(created.get("remark")).isEqualTo("新增备注");
        assertThat(((Number) created.get("status")).intValue()).isEqualTo(1);

        String updatePath = upload(OrgExcelSheetUtils.write(OrgExcelConstants.SHEET_POSITION,
                new String[]{"岗位编号", "岗位名称", "备注"},
                List.of(List.of("IMP-P-1", "", "更新岗位备注"))), "岗位更新.xlsx");
        assertThat(json(post(POS_IMPORT_UPDATE, Map.of("filePath", updatePath)))
                .path("data").path("success").asInt()).isEqualTo(1);
        Map<String, Object> after = jdbc.queryForMap("select name, remark from hros_position "
                + "where job_title_number = 'IMP-P-1' and deleted = false");
        assertThat(after.get("name")).isEqualTo("导入冒烟岗甲");
        assertThat(after.get("remark")).isEqualTo("更新岗位备注");

        List<List<String>> exported = readXlsx(download(exportUrl("/api/org/position/export")));
        assertThat(exported).anyMatch(row -> row.contains("导入冒烟岗甲"));
    }

    /** 部门员工读面: 只出在职 (试用/正式/待离职), 岗位名反查; 查无部门折 ORG-1001 */
    @Test
    void departmentEmployeesListsActiveRowsOnly() {
        long deptId = deptId("SEED-TECH");
        insertPosition(9450L, "冒烟岗位", "IMP-P-EMP");
        insertEmployee(9410L, "IMP-E-01", "冒烟甲", deptId, 9450L, 1);
        insertEmployee(9411L, "IMP-E-02", "冒烟乙", deptId, null, 4);

        JsonNode rows = json(get(EMPLOYEES + deptId)).path("data").path("rows");
        JsonNode hit = findEmployee(rows, 9410L);
        assertThat(hit).isNotNull();
        assertThat(hit.path("empNo").asText()).isEqualTo("IMP-E-01");
        assertThat(hit.path("positionName").asText()).isEqualTo("冒烟岗位");
        assertThat(hit.path("statusText").asText()).isEqualTo("试用");
        assertThat(findEmployee(rows, 9411L)).as("已离职不出行").isNull();

        assertThat(code(get(EMPLOYEES + "99999999"))).isEqualTo("ORG-1001");
        assertThat(code(get(EMPLOYEES + "not-a-number"))).isEqualTo("ORG-1001");
    }

    /** 批量调动: 事件改挂生效; 空/坏 id/非在职/全员已在目标/坏日期/停用目标 六类拒绝 */
    @Test
    void batchChangeMovesEmployeesAndRejectsInvalidInput() {
        long tech = deptId("SEED-TECH");
        long market = deptId("SEED-MKT");
        insertPosition(9451L, "调动岗位", "IMP-P-MOVE");
        insertEmployee(9420L, "IMP-E-11", "冒烟丙", tech, 9451L, 2);
        insertEmployee(9421L, "IMP-E-12", "冒烟丁", tech, null, 4);
        insertDepartment(9460L, null, "冒烟停用部", 1);

        String ok = post(CHANGE, Map.of("destId", String.valueOf(market),
                "empIds", List.of("9420"), "taskDate", "2026-10-22"));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select department_id from hros_employee where id = 9420",
                Long.class)).isEqualTo(market);

        assertThat(code(post(CHANGE, Map.of("destId", String.valueOf(market),
                "empIds", List.of())))).isEqualTo("ORG-1098");
        assertThat(code(post(CHANGE, Map.of("destId", String.valueOf(market),
                "empIds", List.of("abc"))))).isEqualTo("ORG-1099");
        assertThat(code(post(CHANGE, Map.of("destId", String.valueOf(market),
                "empIds", List.of("9421"))))).isEqualTo("ORG-1099");
        assertThat(code(post(CHANGE, Map.of("destId", String.valueOf(market),
                "empIds", List.of("9420"))))).isEqualTo("ORG-1100");
        assertThat(code(post(CHANGE, Map.of("destId", String.valueOf(market),
                "empIds", List.of("9420"), "taskDate", "2026/10/22")))).isEqualTo("ORG-1102");
        assertThat(code(post(CHANGE, Map.of("destId", "9460",
                "empIds", List.of("9420"))))).isEqualTo("ORG-1101");
        assertThat(code(post(CHANGE, Map.of("destId", "99999999",
                "empIds", List.of("9420"))))).isEqualTo("ORG-1101");
    }
}
