package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 人×日矩阵 V487: 选中保密区排班制组时日期轴切换为 21~20 周期 (上月21~本月20),
 * 其他考勤组保持自然月; 行按 groupId 过滤; 封账锁按该组周期标签判定.
 */
class AttendanceMatrixCycleTest extends AttendanceTestSupport {

    private long confidentialDept() {
        return idOf("select id from hros_department where deleted = false "
                + "and name = '镇江保密区' order by id limit 1");
    }

    private long specialGroup(long shiftId, long empId) {
        long groupId = group(shiftId, 2, MON_TO_FRI);
        moveTo(empId, confidentialDept());
        assertOk(bind(groupId, empId));
        return groupId;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rowsOf(String resp) {
        assertOk(resp);
        return JsonPath.parse(resp).read("$.data.rows", List.class);
    }

    @Test
    @DisplayName("排班制保密组: 矩阵日期轴 11/21~12/20 31列且只出本组成员; 固定组仍自然月")
    void specialGroupUsesCycleAxisAndGroupFilter() {
        long shift = stdShift();
        long empSpecial = employee(null);
        long specialGroup = specialGroup(shift, empSpecial);
        long otherGroup = group(shift, 1, MON_TO_FRI);
        employee(otherGroup);

        List<Map<String, Object>> rows = rowsOf(get(
                "/api/attendance/matrix?year=2026&month=12&groupId=" + specialGroup));
        assertThat(rows).hasSize(1);
        assertThat(String.valueOf(rows.get(0).get("groupId"))).isEqualTo(String.valueOf(specialGroup));
        List<Map<String, Object>> days = (List<Map<String, Object>>) rows.get(0).get("days");
        assertThat(days).hasSize(30);
        assertThat(days.get(0).get("date")).isEqualTo("2026-11-21");
        assertThat(days.get(29).get("date")).isEqualTo("2026-12-20");

        List<Map<String, Object>> otherRows = rowsOf(get(
                "/api/attendance/matrix?year=2026&month=12&groupId=" + otherGroup));
        assertThat(otherRows).hasSize(1);
        List<Map<String, Object>> otherDays = (List<Map<String, Object>>) otherRows.get(0).get("days");
        assertThat(otherDays).hasSize(31);
        assertThat(otherDays.get(0).get("date")).isEqualTo("2026-12-01");
        assertThat(otherDays.get(30).get("date")).isEqualTo("2026-12-31");
    }

    @Test
    @DisplayName("封账锁: 特殊组 2026-12 周期封账后仅本组行锁定")
    void cycleSealLocksSpecialGroup() {
        long shift = stdShift();
        long empSpecial = employee(null);
        long specialGroup = specialGroup(shift, empSpecial);
        long otherGroup = group(shift, 1, MON_TO_FRI);
        employee(otherGroup);
        jdbc.update("insert into hros_att_group_month (group_id, stat_year, stat_month, sealed) "
                + "values (?, 2026, 12, true)", specialGroup);

        List<Map<String, Object>> rows = rowsOf(get(
                "/api/attendance/matrix?year=2026&month=12&groupId=" + specialGroup));
        assertThat(rows.get(0).get("locked")).isEqualTo(true);
        List<Map<String, Object>> otherRows = rowsOf(get(
                "/api/attendance/matrix?year=2026&month=12&groupId=" + otherGroup));
        assertThat(otherRows.get(0).get("locked")).isEqualTo(false);
    }
}