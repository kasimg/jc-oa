package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 排班制考勤组可自选班次配置 (V486): 组配置过滤 checkin/self 候选与选班校验;
 * 留空 = 全部工作班可选; 编辑省略字段保留原值; 非排班制组强制清空; 已选班次配置收紧不追溯.
 */
class AttendanceSelfShiftConfigTest extends AttendanceTestSupport {

    private long restShiftId() {
        List<Long> ids = jdbc.queryForList("select id from hros_att_shift where shift_type = 2 "
                + "and deleted = false order by id", Long.class);
        if (!ids.isEmpty()) {
            return ids.get(0);
        }
        String resp = post("/api/attendance/shift/save", Map.of("name", "休息", "shiftType", 2));
        assertOk(resp);
        return idIn(resp);
    }

    private List<String> selfShiftIdsOf(long groupId) {
        return jdbc.queryForList("select jsonb_array_elements_text(self_shift_ids) "
                + "from hros_att_group where id = ?", String.class, groupId);
    }

    /** 组保存请求体 (selfShiftIds null = 不传字段, 空表 = 显式清空) */
    private String saveGroup(String id, String name, long shiftId, int type,
            List<Long> selfShiftIds, long empId) {
        Map<String, Object> body = new HashMap<>();
        if (id != null) {
            body.put("id", id);
        }
        body.put("name", name);
        body.put("shiftId", String.valueOf(shiftId));
        body.put("attendanceType", type);
        body.put("workdays", MON_TO_FRI);
        body.put("enabled", true);
        body.put("employeeIds", empId == 0 ? List.of() : List.of(String.valueOf(empId)));
        if (selfShiftIds != null) {
            body.put("selfShiftIds", selfShiftIds.stream().map(String::valueOf).toList());
        }
        return post("/api/attendance/group/save", body);
    }

    private String optionId(String self) {
        return String.valueOf((Object) JsonPath.read(self,
                "$.data.rows.selfShiftOptions[0].id"));
    }

    private String selfSelectedId(String self) {
        return String.valueOf((Object) JsonPath.read(self, "$.data.rows.selfShiftId"));
    }

    @Test
    @DisplayName("SELF_CONFIG: 组配置过滤候选并拦截选班, 配置收紧后已选班次不追溯")
    void configFiltersOptionsAndSelection() {
        pin("2026-12-22 09:00:00");
        long shiftA = stdShift();
        long shiftB = stdShift();
        long restShift = restShiftId();
        String groupName = uniq("ATT-SELFCFG");
        String created = saveGroup(null, groupName, shiftA, 2, List.of(shiftA), 0);
        assertOk(created);
        long groupId = idIn(created);
        assertThat(selfShiftIdsOf(groupId)).containsExactly(String.valueOf(shiftA));
        long emp = employee(groupId);
        String session = account(emp);
        String self = getAs(session, "/api/checkin/self");
        assertOk(self);
        assertThat(JsonPath.<List<Object>>read(self, "$.data.rows.selfShiftOptions")).hasSize(1);
        assertThat(optionId(self)).isEqualTo(String.valueOf(shiftA));
        assertThat(code(postAs(session, "/api/checkin/shift/select",
                Map.of("shiftId", String.valueOf(shiftB))))).isEqualTo("ATT-1134");
        assertThat(code(postAs(session, "/api/checkin/shift/select",
                Map.of("shiftId", String.valueOf(restShift))))).isEqualTo("ATT-1128");
        assertOk(postAs(session, "/api/checkin/shift/select",
                Map.of("shiftId", String.valueOf(shiftA))));
        // 配置收紧为 B: 已选 A 保留不追溯, 候选只出 B; 重新提交 A 拒, 改选 B 可
        assertOk(saveGroup(String.valueOf(groupId), groupName, shiftA, 2, List.of(shiftB), emp));
        String self2 = getAs(session, "/api/checkin/self");
        assertThat(selfSelectedId(self2)).isEqualTo(String.valueOf(shiftA));
        assertThat(JsonPath.<List<Object>>read(self2, "$.data.rows.selfShiftOptions")).hasSize(1);
        assertThat(optionId(self2)).isEqualTo(String.valueOf(shiftB));
        assertThat(code(postAs(session, "/api/checkin/shift/select",
                Map.of("shiftId", String.valueOf(shiftA))))).isEqualTo("ATT-1134");
        assertOk(postAs(session, "/api/checkin/shift/select",
                Map.of("shiftId", String.valueOf(shiftB))));
    }

    @Test
    @DisplayName("SELF_CONFIG: 留空=全部工作班; 省略字段保留原配置; 休息班/非排班制组清空")
    void emptyPreserveAndNonScheduledRules() {
        pin("2026-12-22 09:00:00");
        long shiftA = stdShift();
        long shiftB = stdShift();
        long restShift = restShiftId();
        String groupName = uniq("ATT-SELFCFG-EMPTY");
        String created = saveGroup(null, groupName, shiftA, 2, List.of(shiftA), 0);
        assertOk(created);
        long groupId = idIn(created);
        long emp = employee(groupId);
        String session = account(emp);
        assertOk(saveGroup(String.valueOf(groupId), groupName, shiftA, 2, List.of(shiftB), emp));
        assertOk(saveGroup(String.valueOf(groupId), groupName, shiftA, 2, null, emp));
        assertThat(selfShiftIdsOf(groupId)).containsExactly(String.valueOf(shiftB));
        assertOk(saveGroup(String.valueOf(groupId), groupName, shiftA, 2, List.of(), emp));
        assertThat(selfShiftIdsOf(groupId)).isEmpty();
        assertThat(JsonPath.<List<Object>>read(getAs(session, "/api/checkin/self"),
                "$.data.rows.selfShiftOptions")).hasSizeGreaterThanOrEqualTo(2);
        assertThat(code(saveGroup(null, uniq("ATT-SELFCFG-BAD"), shiftA, 2,
                List.of(restShift), 0))).isEqualTo("ATT-1128");
        String fixed = saveGroup(null, uniq("ATT-SELFCFG-FIXED"), shiftA, 1, List.of(shiftA), 0);
        assertOk(fixed);
        assertThat(selfShiftIdsOf(idIn(fixed))).isEmpty();
    }
}