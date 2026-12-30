package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 基地经营边界开关、三互斥校验与改绑二次确认集成测试 (ticket 01).
 */
@Tag("data-safety")
class BaseOperatingBoundaryTest extends BaseTestSupport {

    private static final String BASE_OPERATING_TOGGLE = "/api/base/operating/toggle";

    @Test
    void newBaseDefaultsToOperatingDisabled_andUnboundOrNonBoundaryRejected() {
        assertThat(baseRow(baseId).get("operatingEnabled")).isEqualTo(false);

        jdbc.update("insert into base_info (dept_id, code, name, status) values (null, 'BASE-UNB', '未绑定基地', 1)");
        long unboundId = jdbc.queryForObject("select id from base_info where code = 'BASE-UNB'", Long.class);
        assertThat(code(postAs(adminCookie, BASE_OPERATING_TOGGLE,
                Map.of("id", unboundId, "operatingEnabled", true)))).isEqualTo("BASE-1041");

        jdbc.update("insert into hros_department (id, name, category, status) OVERRIDING SYSTEM VALUE "
                + "select 918001, '普通部门节点', 2, 2 where not exists (select 1 from hros_department where id = 918001)");
        jdbc.update("insert into base_info (dept_id, code, name, status) values (918001, 'BASE-NONB', '非边界基地', 1)");
        long nonBoundaryId = jdbc.queryForObject("select id from base_info where code = 'BASE-NONB'", Long.class);
        assertThat(code(postAs(adminCookie, BASE_OPERATING_TOGGLE,
                Map.of("id", nonBoundaryId, "operatingEnabled", true)))).isEqualTo("BASE-1003");
    }

    @Test
    void confidentialAndNestedOverlapRejected_whileCleanNodeEnables() {
        long confRootId = ensureConfidentialRoot();
        jdbc.update("insert into hros_department (id, name, category, status, parent_id) OVERRIDING SYSTEM VALUE "
                + "select 918002, '保密区下挂分支', 5, 2, ? where not exists (select 1 from hros_department where id = 918002)",
                confRootId);
        jdbc.update("insert into base_info (dept_id, code, name, status) values (?, 'BASE-CONF-R', '保密区直挂', 1)",
                confRootId);
        long confBaseId = jdbc.queryForObject("select id from base_info where code = 'BASE-CONF-R'", Long.class);
        assertThat(code(postAs(adminCookie, BASE_OPERATING_TOGGLE,
                Map.of("id", confBaseId, "operatingEnabled", true)))).isEqualTo("BASE-1042");

        jdbc.update("delete from base_info where id = ?", confBaseId);
        jdbc.update("insert into base_info (dept_id, code, name, status) values (918002, 'BASE-CONF-C', '保密区子挂', 1)");
        long confChildBaseId = jdbc.queryForObject("select id from base_info where code = 'BASE-CONF-C'", Long.class);
        assertThat(code(postAs(adminCookie, BASE_OPERATING_TOGGLE,
                Map.of("id", confChildBaseId, "operatingEnabled", true)))).isEqualTo("BASE-1042");
        jdbc.update("delete from base_info where id = ?", confChildBaseId);

        assertNestedOverlapAndCleanEnable();
    }

    private void assertNestedOverlapAndCleanEnable() {
        jdbc.update("insert into hros_department (id, name, category, status, parent_id) OVERRIDING SYSTEM VALUE "
                + "select 918003, '主基地子树分支', 5, 2, ? where not exists (select 1 from hros_department where id = 918003)",
                DEPT_ID);
        jdbc.update("insert into base_info (dept_id, code, name, status) values (918003, 'BASE-NEST', '嵌套基地', 1)");
        long nestedId = jdbc.queryForObject("select id from base_info where code = 'BASE-NEST'", Long.class);
        assertThat(code(postAs(adminCookie, BASE_OPERATING_TOGGLE,
                Map.of("id", nestedId, "operatingEnabled", true)))).isEqualTo("BASE-1038");
        assertThat(code(postAs(adminCookie, BASE_OPERATING_TOGGLE,
                Map.of("id", baseId, "operatingEnabled", true)))).isEqualTo("BASE-1039");
        jdbc.update("delete from base_info where id = ?", nestedId);

        assertThat(code(postAs(adminCookie, BASE_OPERATING_TOGGLE,
                Map.of("id", baseId, "operatingEnabled", true)))).isEqualTo("OK");
        assertThat(baseRow(baseId).get("operatingEnabled")).isEqualTo(true);

        assertThat(code(postAs(adminCookie, BASE_SAVE, Map.of(
                "name", "新建保密区", "deptId", 918002L, "status", 1, "operatingEnabled", true))))
                .isEqualTo("BASE-1042");
    }

    @Test
    void rebindAfterOperatingEnabled_requiresConfirmationAndMutualExclusion_andPreservesHistory() {
        // 先开启基地经营核算并造一条历史任务和量结记录
        assertThat(code(postAs(adminCookie, BASE_OPERATING_TOGGLE,
                Map.of("id", baseId, "operatingEnabled", true)))).isEqualTo("OK");
        String taskRes = postAs(pmCookie, TASK_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", baseId,
                "dataType", "语音转写", "unit", "条", "stage", "标注"));
        assertThat(code(taskRes)).isEqualTo("OK");
        long taskId = Long.parseLong(String.valueOf(JsonPath.parse(taskRes).read("$.data.id", Object.class)));

        // 未带 confirmRebind=true 改绑组织被拦截
        assertThat(code(postAs(adminCookie, BASE_SAVE, Map.of(
                "id", baseId, "name", "基地测试", "deptId", DEPT_OTHER_ID, "status", 1))))
                .isEqualTo("BASE-1043");
        assertThat(String.valueOf(baseRow(baseId).get("deptId"))).isEqualTo(String.valueOf(DEPT_ID));

        // 带 confirmRebind=true 但新节点在保密区下仍拦截
        long confRootId = ensureConfidentialRoot();
        jdbc.update("insert into hros_department (id, name, category, status, parent_id) OVERRIDING SYSTEM VALUE "
                + "select 918004, '保密区改绑目标', 5, 2, ? where not exists (select 1 from hros_department where id = 918004)",
                confRootId);
        assertThat(code(postAs(adminCookie, BASE_SAVE, Map.of(
                "id", baseId, "name", "基地测试", "deptId", 918004L, "status", 1, "confirmRebind", true))))
                .isEqualTo("BASE-1042");

        // 带 confirmRebind=true 改绑到干净节点成功，且历史任务 base_id 保持不变
        assertThat(code(postAs(adminCookie, BASE_SAVE, Map.of(
                "id", baseId, "name", "基地测试", "deptId", DEPT_OTHER_ID, "status", 1, "confirmRebind", true))))
                .isEqualTo("OK");
        assertThat(String.valueOf(baseRow(baseId).get("deptId"))).isEqualTo(String.valueOf(DEPT_OTHER_ID));
        assertThat(baseRow(baseId).get("operatingEnabled")).isEqualTo(true);

        Long taskBaseId = jdbc.queryForObject("select base_id from base_task where id = ?", Long.class, taskId);
        assertThat(taskBaseId).isEqualTo(baseId);
        assertThat(new BigDecimal(String.valueOf(baseRow(baseId).get("runningTasks")))).isEqualByComparingTo("1");
    }

    private long ensureConfidentialRoot() {
        List<Long> ids = jdbc.queryForList(
                "select id from hros_department where deleted = false and name = '镇江保密区' order by id limit 1",
                Long.class);
        if (!ids.isEmpty()) {
            return ids.get(0);
        }
        jdbc.update("insert into hros_department (id, name, category, status) OVERRIDING SYSTEM VALUE "
                + "values (918999, '镇江保密区', 5, 2)");
        return 918999L;
    }

    private Map<String, Object> baseRow(long id) {
        return rows(fetchAs("/api/bases", adminCookie)).stream()
                .filter(r -> String.valueOf(r.get("id")).equals(String.valueOf(id)))
                .findFirst().orElseThrow();
    }
}
