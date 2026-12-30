package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 三组件三栏钉测 (审批表单与流程整理 v4 D1/D4, 自 ApprovalComponentPresetFlowTest 拆出控文件长):
 * 外出/出差/加班字段 key 恰 [startDate,endDate,duration], 名称/必填锁死/折算展示逐项符合表;
 * 多一条或少一条即红 (v2 五栏落地偏差的回归钉)。
 */
class ApprovalComponentThreeColumnTest extends PersonnelFlowTestSupport {

    private static final String LIST_PATH = "/api/approval/customtype";

    @Test
    @DisplayName("三组件三栏: 字段 key 恰三条, 开始/结束必填锁死, 时长折算展示")
    @SuppressWarnings("unchecked")
    void threeColumnFieldsOfTripOutingOvertime() {
        List<Map<String, Object>> rows = plainRows(get(LIST_PATH));
        Map<String, String> durationNames = Map.of(
                "outing", "外出时长", "trip", "外出时长", "overtime", "加班时长");
        for (String key : List.of("outing", "trip", "overtime")) {
            List<Map<String, Object>> fields =
                    (List<Map<String, Object>>) byComponent(rows, key).get("fields");
            assertThat(fields.stream().map((f) -> f.get("key")).toList())
                    .as(key + " 字段 key 恰三条 (多余/缺失即红)").containsExactly(
                            "startDate", "endDate", "duration");
            assertThat(fieldOf(fields, "startDate")).as(key + " 开始时间必填锁死")
                    .containsEntry("name", "开始时间").containsEntry("renameable", false)
                    .containsEntry("requiredLocked", true).containsEntry("input", true);
            assertThat(fieldOf(fields, "endDate")).as(key + " 结束时间必填锁死")
                    .containsEntry("name", "结束时间").containsEntry("renameable", false)
                    .containsEntry("requiredLocked", true).containsEntry("input", true);
            assertThat(fieldOf(fields, "duration")).as(key + " 时长 = 两端时刻直差折算展示, 服务端算分钟")
                    .containsEntry("name", durationNames.get(key)).containsEntry("renameable", false)
                    .containsEntry("requiredLocked", false).containsEntry("input", false);
        }
    }

    private Map<String, Object> byComponent(List<Map<String, Object>> rows, String key) {
        return rows.stream().filter((r) -> key.equals(r.get("component")))
                .findFirst().orElseThrow();
    }

    private Map<String, Object> fieldOf(List<Map<String, Object>> fields, String key) {
        return fields.stream().filter((f) -> key.equals(f.get("key"))).findFirst().orElseThrow();
    }
}