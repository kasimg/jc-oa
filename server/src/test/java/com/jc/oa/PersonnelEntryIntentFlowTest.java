package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 入职入口层集成测试: 待入职建档/改资料 → 放弃入职 (-1→-2) → 删除池记录;
 * 批量确认入职逐行容错 (未来入职日显式 PER-1006); 入职登记表字段配置只读回面。
 */
class PersonnelEntryIntentFlowTest extends PersonnelFlowTestSupport {

    @Test
    void intentCreateUpdateAndList() {
        String created = post("/api/personnel/intent/save", Map.of(
                "empName", "待入职甲", "sex", 1, "mobile", "13800000001",
                "hireDate", OaTime.DATE.format(OaTime.today().plusDays(10)),
                "workType", 0, "probationMonths", 3,
                "departmentId", String.valueOf(deptTech),
                "positionId", String.valueOf(posDev), "remark", "背调中"));
        assertThat(code(created)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(created, "id"));
        jdbc.update("update hros_employee set emp_no = ? where id = ?", "FLOW-INTENT-A", id);
        assertThat(workStatusOf(id)).isEqualTo(-1);
        assertThat(dataValue(created, "departmentName")).isEqualTo("技术部");
        assertThat(dataValue(created, "remark")).isEqualTo("背调中");

        List<Map<String, Object>> waiting = rows(
                get("/api/personnel/intent/list?keyword=待入职甲"));
        assertThat(waiting).hasSize(1);
        assertThat(String.valueOf(waiting.get(0).get("workTypeText"))).isEqualTo("全职");
        assertThat(String.valueOf(waiting.get(0).get("probationMonths"))).isEqualTo("3");
        assertThat(String.valueOf(waiting.get(0).get("remark"))).isEqualTo("背调中");

        String updated = post("/api/personnel/intent/save", Map.of(
                "id", String.valueOf(id), "empName", "待入职甲", "sex", 1,
                "mobile", "13900000002",
                "hireDate", OaTime.DATE.format(OaTime.today().plusDays(12)),
                "workType", 0, "probationMonths", 3, "remark", "背调中"));
        assertThat(code(updated)).isEqualTo("OK");
        assertThat(dataValue(updated, "mobile")).isEqualTo("13900000002");
        assertThat(dataValue(updated, "remark")).isEqualTo("背调中");

        assertThat(code(post("/api/personnel/intent/save", Map.of(
                "empName", "待入职甲", "sex", 1, "mobile", "13800000001",
                "hireDate", OaTime.DATE.format(OaTime.today()),
                "workType", 9)))).isEqualTo("PER-1051");
    }

    @Test
    void giveUpAndDeleteIntent() {
        long id = createIntent("FLOW-INTENT-A", "待入职甲", 3, OaTime.today().plusDays(3));

        String gaveUp = post("/api/personnel/intent/give-up",
                Map.of("ids", List.of(String.valueOf(id), "99999999")));
        assertThat(code(gaveUp)).isEqualTo("OK");
        assertThat(number(gaveUp, "successCount")).isEqualTo(1);
        assertThat(number(gaveUp, "errorCount")).isEqualTo(1);
        assertThat(workStatusOf(id)).isEqualTo(-2);
        assertThat(jdbc.queryForObject("select give_up_dt is not null from hros_employee "
                + "where id = ?", Boolean.class, id)).isTrue();
        assertThat(rows(get("/api/personnel/intent/list?keyword=待入职甲"))).isEmpty();
        assertThat(rows(get("/api/personnel/intent/give-up-list?keyword=待入职甲")))
                .hasSize(1);

        assertThat(number(post("/api/personnel/intent/give-up",
                Map.of("ids", List.of(String.valueOf(id)))), "errorCount")).isEqualTo(1);

        String deleted = post("/api/personnel/intent/delete",
                Map.of("ids", List.of(String.valueOf(id))));
        assertThat(code(deleted)).isEqualTo("OK");
        assertThat(number(deleted, "successCount")).isEqualTo(1);
        assertThat(deletedOf(id)).isTrue();
        assertThat(rows(get("/api/personnel/intent/give-up-list?keyword=待入职甲")))
                .isEmpty();
    }

    @Test
    void bulkConfirmEntryTurnsIntentIntoRoster() {
        long probation = createIntent("FLOW-INTENT-B", "待入职乙", 3, OaTime.today());
        long future = createIntent("FLOW-INTENT-C", "待入职丙", 3,
                OaTime.today().plusDays(5));
        long formal = createIntent("FLOW-INTENT-D", "待入职丁", 0, OaTime.today());

        String result = post("/api/personnel/employee/bulk-confirm-entry",
                Map.of("ids", List.of(String.valueOf(probation), String.valueOf(future),
                        String.valueOf(formal), "99999999")));
        assertThat(code(result)).isEqualTo("OK");
        assertThat(number(result, "successCount")).isEqualTo(2);
        assertThat(number(result, "errorCount")).isEqualTo(2);
        assertThat(workStatusOf(probation)).isEqualTo(1);
        assertThat(workStatusOf(formal)).isEqualTo(2);
        assertThat(workStatusOf(future)).isEqualTo(-1);

        List<Map<String, Object>> careers = plainRows(
                get("/api/personnel/employee/careers?id=" + probation));
        assertThat(careers).hasSize(1);
        assertThat(String.valueOf(careers.get(0).get("recordType"))).isEqualTo("1");
        List<Map<String, Object>> histories = rows(
                get("/api/personnel/employee/hr-history?employeeId=" + probation));
        assertThat(histories).hasSize(1);
        assertThat(String.valueOf(histories.get(0).get("content"))).contains("办理了入职");

        assertThat(number(post("/api/personnel/employee/bulk-confirm-entry",
                Map.of("ids", List.of(String.valueOf(probation)))), "errorCount")).isEqualTo(1);
    }

    @Test
    void entrySignFieldCatalogIsReadOnlyBlocks() {
        List<Map<String, Object>> blocks = plainRows(get("/api/personnel/entry-sign/fields"));
        assertThat(blocks).hasSizeGreaterThanOrEqualTo(10);
        assertThat(blocks).anySatisfy(block -> {
            assertThat(String.valueOf(block.get("multiple"))).isEqualTo("false");
            List<?> items = (List<?>) block.get("items");
            assertThat(items).anySatisfy(raw -> {
                Map<?, ?> item = (Map<?, ?>) raw;
                assertThat(String.valueOf(item.get("title"))).isEqualTo("姓名");
                assertThat(String.valueOf(item.get("required"))).isEqualTo("true");
            });
        });
        assertThat(blocks).anySatisfy(block -> {
            assertThat(String.valueOf(block.get("multiple"))).isEqualTo("true");
            assertThat((List<?>) block.get("items")).isNotEmpty();
        });
    }

    private long createIntent(String empNo, String name, int probation, LocalDate hire) {
        String created = post("/api/personnel/intent/save", Map.of(
                "empName", name, "sex", 1,
                "hireDate", OaTime.DATE.format(hire), "workType", 0,
                "probationMonths", probation,
                "departmentId", String.valueOf(deptTech),
                "positionId", String.valueOf(posDev)));
        assertThat(code(created)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(created, "id"));
        jdbc.update("update hros_employee set emp_no = ? where id = ?", empNo, id);
        return id;
    }
}
