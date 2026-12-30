package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目业务选项集成测试 (计划档 §3.1 C O1–O4): 三组实时读取与排序 / 已删与停用与别类字典排除 /
 * 空数组不报错 / 供应商会话 403。夹具自建自清 (prj_customer_stage / sys_dict_data)。
 */
class AiProjectOptionsTest extends AiTestSupport {

    private static final String PATH = "/api/ai/v1/projects/options";
    private static final List<String> STAGE_NAMES = List.of("标准环节", "AIQ环节丙", "AIQ环节乙",
            "AIQ环节甲", "AIQ已删环节");
    private static final List<String> DICT_VALUES = List.of("短视频分类", "AIQ-类型前", "AIQ-类型后",
            "AIQ-停用类型", "条", "AIQ-单位前", "AIQ-单位后");

    @BeforeEach
    void cleanAiKeys() {
        cleanTables("ai_api_key");
    }

    @AfterEach
    void removeFixtures() {
        for (String name : STAGE_NAMES) {
            jdbc.update("delete from prj_customer_stage where name = ?", name);
        }
        for (String value : DICT_VALUES) {
            jdbc.update("delete from sys_dict_data where dict_value = ?", value);
        }
        jdbc.update("delete from sys_dict_data where dict_type = 'aiqOther'");
    }

    @Test
    void o1ReturnsLiveStagesAndEnabledDictOptionsInOrder() {
        insertStage("标准环节", "[\"验收\",\"交付\"]", 0);
        insertStage("AIQ环节丙", "[\"丙环节\"]", 0);
        insertStage("AIQ环节乙", "[\"乙环节\"]", 5);
        insertStage("AIQ环节甲", "[\"甲环节\"]", 5);
        insertDict("dataType", "短视频分类", "短视频分类", 0, 0, false);
        insertDict("dataType", "AIQ-类型后", "AIQ-类型后", 2, 0, false);
        insertDict("dataType", "AIQ-类型前", "AIQ-类型前", 1, 0, false);
        insertDict("unit", "条", "条", 0, 0, false);
        insertDict("unit", "AIQ-单位后", "AIQ-单位后", 2, 0, false);
        insertDict("unit", "AIQ-单位前", "AIQ-单位前", 1, 0, false);

        String body = getOptions(keyOf(account("aio_o1", "选项账号", "business")));
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        assertThatO1Stages(body);
        assertThatO1Dicts(body);
    }

    private static void assertThatO1Stages(String body) {
        List<Map<String, Object>> stages = JsonPath.read(body, "$.data.customerStages");
        List<Object> stageNames = stages.stream().map(row -> row.get("name"))
                .filter(name -> "标准环节".equals(name) || String.valueOf(name).startsWith("AIQ环节"))
                .toList();
        assertThat(stageNames).containsExactly("标准环节", "AIQ环节丙", "AIQ环节乙", "AIQ环节甲");
        Map<String, Object> standard = stages.stream()
                .filter(row -> "标准环节".equals(row.get("name"))).findFirst().orElseThrow();
        assertThat(standard).containsOnlyKeys("id", "name", "stages", "sortNo")
                .containsEntry("name", "标准环节").containsEntry("sortNo", 0);
        assertThat(String.valueOf(standard.get("id"))).isNotBlank();
        assertThat(standard.get("stages")).isEqualTo(List.of("验收", "交付"));
    }

    private static void assertThatO1Dicts(String body) {
        List<Map<String, Object>> dataTypes = JsonPath.read(body, "$.data.dataTypes");
        List<Object> dataTypeValues = dataTypes.stream().map(row -> row.get("value"))
                .filter(v -> List.of("短视频分类", "AIQ-类型前", "AIQ-类型后").contains(v)).toList();
        assertThat(dataTypeValues).containsExactly("短视频分类", "AIQ-类型前", "AIQ-类型后");
        assertThat(dataTypes.stream().filter(row -> "短视频分类".equals(row.get("value")))
                .findFirst().orElseThrow()).containsOnlyKeys("value", "label")
                .containsEntry("value", "短视频分类").containsEntry("label", "短视频分类");
        List<Map<String, Object>> units = JsonPath.read(body, "$.data.units");
        List<Object> unitValues = units.stream().map(row -> row.get("value"))
                .filter(v -> List.of("条", "AIQ-单位前", "AIQ-单位后").contains(v)).toList();
        assertThat(unitValues).containsExactly("条", "AIQ-单位前", "AIQ-单位后");
        assertThat(units.stream().filter(row -> "条".equals(row.get("value")))
                .findFirst().orElseThrow()).containsOnlyKeys("value", "label")
                .containsEntry("value", "条").containsEntry("label", "条");
    }

    @Test
    void o2DeletedDisabledAndOtherDictTypeRowsExcluded() {
        insertStage("AIQ已删环节", "[\"已删\"]", 0);
        jdbc.update("update prj_customer_stage set deleted = true where name = ?", "AIQ已删环节");
        insertDict("dataType", "AIQ-停用类型", "AIQ-停用类型", 0, 1, false);
        insertDict("unit", "AIQ-停用类型", "AIQ-停用类型", 0, 0, true);
        insertDict("aiqOther", "AIQ-他类", "AIQ-他类", 0, 0, false);

        String body = getOptions(keyOf(account("aio_o2", "选项账号", "business")));
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<List<Map<String, Object>>>read(body, "$.data.customerStages"))
                .extracting(row -> row.get("name")).doesNotContain("AIQ已删环节");
        assertThat(JsonPath.<List<Map<String, Object>>>read(body, "$.data.dataTypes"))
                .extracting(row -> row.get("value")).doesNotContain("AIQ-停用类型", "AIQ-他类");
        assertThat(JsonPath.<List<Map<String, Object>>>read(body, "$.data.units"))
                .extracting(row -> row.get("value")).doesNotContain("AIQ-停用类型", "AIQ-他类");
    }

    @Test
    void o3NoEnabledDictRowsGivesEmptyArrays() {
        jdbc.update("delete from sys_dict_data where dict_type in ('dataType', 'unit')");
        String body = getOptions(keyOf(account("aio_o3", "选项账号", "business")));
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<List<Object>>read(body, "$.data.dataTypes")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(body, "$.data.units")).isEmpty();
    }

    @Test
    void o4SupplierRoleGets403Forbidden() {
        ResponseEntity<String> resp = exchange(keyOf(account("aio_o4_sup", "供应商会话", "supplier")));
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        String body = resp.getBody();
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(body)).isEqualTo("AI-0008");
        assertThat((String) JsonPath.read(body, "$.message")).isEqualTo("无权执行该操作");
        assertThat((Boolean) JsonPath.read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
    }

    // ---------- 夹具 ----------

    private Long account(String username, String nickname, String roleKey) {
        Long userId = resetUser(username, nickname);
        if (roleKey != null) {
            bindRole(userId, roleKey);
        }
        return userId;
    }

    private String keyOf(Long userId) {
        return createKey(userId, "项目选项").key();
    }

    private String getOptions(String rawKey) {
        ResponseEntity<String> resp = exchange(rawKey);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private ResponseEntity<String> exchange(String rawKey) {
        return rest.exchange(PATH, HttpMethod.GET, new HttpEntity<>(bearerHeader(rawKey)),
                String.class);
    }

    private void insertStage(String name, String stagesJson, int sortNo) {
        jdbc.update("delete from prj_customer_stage where name = ?", name);
        jdbc.update("""
                insert into prj_customer_stage (name, stages, sort_no) values (?, ?::jsonb, ?)
                """, name, stagesJson, sortNo);
    }

    private void insertDict(String dictType, String label, String value, int sort, int status,
            boolean deleted) {
        jdbc.update("delete from sys_dict_data where dict_type = ? and dict_value = ?",
                dictType, value);
        jdbc.update("""
                insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status,
                                           deleted)
                values (?, ?, ?, ?, ?, ?)
                """, dictType, label, value, sort, status, deleted);
    }
}
