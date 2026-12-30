package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 员工主档闸集成测试 (红线 I 节 24: 规则外置 PersonnelEmployeeValidator 后的行为钉):
 * 工号唯一 PER-1004 (重复建档) / 部门引用 PER-1010 (查无) / 确认入职未来日期 PER-1006。
 */
class PersonnelEmployeeValidatorFlowTest extends PersonnelFlowTestSupport {

    @Test
    void saveRejectsDuplicateEmpNo() {
        onboard("VL-UNIQ-01", "闸测唯一甲", 1, OaTime.today().minusDays(10));
        String dup = post("/api/personnel/employee/save", Map.of(
                "empNo", "VL-UNIQ-01", "empName", "闸测唯一乙", "sex", 1));
        assertThat(code(dup)).isEqualTo("PER-1004");
    }

    @Test
    void saveRejectsUnknownDepartment() {
        String blocked = post("/api/personnel/employee/save", Map.of(
                "empName", "闸测部门引用", "sex", 1, "departmentId", "999999"));
        assertThat(code(blocked)).isEqualTo("PER-1010");
    }

    @Test
    void confirmEntryRejectsFutureHireDate() {
        String saved = post("/api/personnel/employee/save", Map.of(
                "empNo", "VL-FUTURE-01", "empName", "闸测未来日", "sex", 1));
        assertThat(code(saved)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(saved, "id"));
        String future = OaTime.DATE.format(OaTime.today().plusDays(3));
        String blocked = post("/api/personnel/employee/confirm-entry", Map.of(
                "id", String.valueOf(id), "hireDate", future, "probationMonths", 1));
        assertThat(code(blocked)).isEqualTo("PER-1006");
    }
}
