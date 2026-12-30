package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 入职→转正动线集成测试: 状态机 -1→1→2, 任职段与人事动态留痕, 批量转正逐行容错,
 * 试用到期提醒与离职原因字典读面形状。
 */
class PersonnelEntryFlowTest extends PersonnelFlowTestSupport {

    @Test
    void entryFormalizeWritesCareerAndHistory() {
        String saved = post("/api/personnel/employee/save", Map.of("empNo", "FLOW-ENTRY",
                "empName", "流程入职", "sex", 1, "departmentId", String.valueOf(deptTech),
                "positionId", String.valueOf(posDev)));
        assertThat(code(saved)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(saved, "id"));
        assertThat(workStatusOf(id)).isEqualTo(-1);

        LocalDate hire = OaTime.today().minusDays(75);
        String confirmed = post("/api/personnel/employee/confirm-entry", Map.of(
                "id", String.valueOf(id), "hireDate", OaTime.DATE.format(hire),
                "probationMonths", 3));
        assertThat(code(confirmed)).isEqualTo("OK");
        assertThat(workStatusOf(id)).isEqualTo(1);

        List<Map<String, Object>> careers = plainRows(
                get("/api/personnel/employee/careers?id=" + id));
        assertThat(careers).hasSize(1);
        assertThat(String.valueOf(careers.get(0).get("recordType"))).isEqualTo("1");
        assertThat(String.valueOf(careers.get(0).get("startDt")))
                .isEqualTo(OaTime.DATE.format(hire));
        assertThat(careers.get(0).get("endDt")).isEqualTo("");

        List<Map<String, Object>> histories = rows(
                get("/api/personnel/employee/hr-history?employeeId=" + id));
        assertThat(histories).hasSize(1);
        assertThat(String.valueOf(histories.get(0).get("content"))).contains("办理了入职");
        assertThat(String.valueOf(histories.get(0).get("empDetailUrl")))
                .isEqualTo("ehr://employee/detail/" + id);

        List<Map<String, Object>> probations = plainRows(get("/api/personnel/employee/probations"));
        assertThat(probations).anySatisfy(row -> {
            assertThat(String.valueOf(row.get("employeeId"))).isEqualTo(String.valueOf(id));
            assertThat(String.valueOf(row.get("dueDate")))
                    .isEqualTo(OaTime.DATE.format(hire.plusMonths(3)));
        });
    }

    @Test
    void formalizeMovesToFormalAndBatchRejectsNonProbation() {
        long id = onboard("FLOW-FORMAL", "流程转正", 3, OaTime.today().minusDays(75));
        LocalDate formalDate = OaTime.today().minusDays(5);

        String formalized = post("/api/personnel/employee/formalize", Map.of(
                "id", String.valueOf(id), "formalDate", OaTime.DATE.format(formalDate)));
        assertThat(code(formalized)).isEqualTo("OK");
        assertThat(workStatusOf(id)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select formal_dt::text from hros_employee where id = ?",
                String.class, id)).isEqualTo(OaTime.DATE.format(formalDate));

        String batch = post("/api/personnel/employee/batch-formalize",
                Map.of("ids", List.of(String.valueOf(id))));
        assertThat(code(batch)).isEqualTo("OK");
        assertThat(number(batch, "successCount")).isZero();
        assertThat(number(batch, "errorCount")).isEqualTo(1);

        List<Map<String, Object>> histories = rows(
                get("/api/personnel/employee/hr-history?employeeId=" + id));
        assertThat(histories).hasSize(2);
        assertThat(String.valueOf(histories.get(0).get("content"))).contains("已转正");
    }

    @Test
    void leaveReasonDictionaryHasFiveGroupsAndTwentySixItems() {
        List<Map<String, Object>> groups = plainRows(get("/api/personnel/leave/reasons"));
        assertThat(groups).hasSize(5);
        int items = groups.stream().mapToInt(g -> ((List<?>) g.get("reasons")).size()).sum();
        assertThat(items).isEqualTo(26);
        assertThat(groups).allSatisfy(group ->
                assertThat(String.valueOf(group.get("name"))).isNotBlank());
    }
}
