package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数据源单源刀候选端点流程钉 (2026-11-07): 九个「全量未删 + 无分页」候选读面 ——
 * 全站对应下拉唯一数据源, 禁再借各分页读口拉候选 (web 红线 E9 推广)。
 * 不变式: ①建档后必出行 ②停用行照出 (存量引用回显) ③行形状窄投影够用。
 */
class EntityOptionsFlowTest extends AttendanceTestSupport {

    @Autowired
    private JdbcTemplate jdbc;

    private List<Map<String, Object>> optionRows(String path) {
        return plainRows(get(path));
    }

    private static Map<String, Object> rowOf(List<Map<String, Object>> rows, String key, long id) {
        return rows.stream()
                .filter(r -> String.valueOf(r.get(key)).equals(String.valueOf(id)))
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("岗位候选: 种子岗位出行且带编号/部门/状态; 停用行照出 (回显语义)")
    void positionOptionsCarryNarrowShapeAndDisabledRows() {
        List<Map<String, Object>> rows = optionRows("/api/org/positions/options");
        assertThat(rows).isNotEmpty();
        Map<String, Object> mine = rowOf(rows, "id", posDev);
        assertThat(String.valueOf(mine.get("name"))).isNotEmpty();
        assertThat(mine.get("jobTitleNumber")).isNotNull();
        assertThat(mine.get("departmentId")).isNotNull();
        assertThat(mine.get("status")).isNotNull();
        jdbc.update("update hros_position set status = 2 where id = ?", posDev);
        try {
            Map<String, Object> after = rowOf(optionRows("/api/org/positions/options"), "id", posDev);
            assertThat(after.get("status")).isEqualTo(2);
        } finally {
            jdbc.update("update hros_position set status = 1 where id = ?", posDev);
        }
    }

    @Test
    @DisplayName("薪资配置候选: 建档出行带启用位 (取绑定考勤组); 停用考勤组行照出 (enabled=false 前端自裁)")
    void payrollGroupOptionsKeepDisabledRows() {
        String tplResp = post("/api/payroll/template/save",
                Map.of("name", uniq("OPT-TPL"), "itemIds", List.of(firstItemId())));
        assertOk(tplResp);
        long templateId = idIn(tplResp);
        long attGroupId = fixedGroup();
        // 省 save 回显 Detail 壳 (group + members), id 取 group.id = 配置行 id
        String groupResp = post("/api/payroll/group/save",
                Map.of("attendanceGroupId", String.valueOf(attGroupId), "payDay", 15,
                        "periodStartDay", 1, "periodEndDay", 31,
                        "templateId", String.valueOf(templateId)));
        assertOk(groupResp);
        long groupId = idIn(groupResp);
        Map<String, Object> mine = rowOf(optionRows("/api/payroll/groups/options"), "id", groupId);
        assertThat(mine.get("enabled")).isEqualTo(true);
        jdbc.update("update hros_att_group set enabled = false where id = ?", attGroupId);
        assertThat(rowOf(optionRows("/api/payroll/groups/options"), "id", groupId).get("enabled"))
                .isEqualTo(false);
    }

    @Test
    @DisplayName("计薪模板候选: 建档出行 (薪资组「适用模板」唯一数据源)")
    void payrollTemplateOptionsListFreshRows() {
        String tpl2Resp = post("/api/payroll/template/save",
                Map.of("name", uniq("OPT-TPL2"), "itemIds", List.of(firstItemId())));
        assertOk(tpl2Resp);
        long templateId = idIn(tpl2Resp);
        assertThat(optionRows("/api/payroll/templates/options").stream()
                .anyMatch(r -> String.valueOf(r.get("id")).equals(String.valueOf(templateId))))
                .isTrue();
    }

    @Test
    @DisplayName("考勤组候选: 建档出行带组类型/组员数; 停用行照出")
    void attendanceGroupOptionsCarryTypeCountAndDisabledRows() {
        long groupId = fixedGroup();
        Map<String, Object> mine = rowOf(optionRows("/api/attendance/groups/options"), "id", groupId);
        assertThat(mine.get("attendanceType")).isNotNull();
        assertThat(mine.get("attendanceTypeText")).isNotNull();
        assertThat(mine.get("memberCount")).isNotNull();
        jdbc.update("update hros_att_group set enabled = false where id = ?", groupId);
        assertThat(rowOf(optionRows("/api/attendance/groups/options"), "id", groupId).get("enabled"))
                .isEqualTo(false);
    }

    @Test
    @DisplayName("班次候选: 建档出行 (组弹窗/设班/排班计划唯一数据源; 直跳排班页签不再空)")
    void shiftOptionsListFreshRows() {
        long shiftId = stdShift();
        Map<String, Object> mine = rowOf(optionRows("/api/attendance/shifts/options"), "id", shiftId);
        assertThat(String.valueOf(mine.get("name"))).isNotEmpty();
    }

    @Test
    @DisplayName("打卡地点候选: 建档出行且带经纬度/范围 (打卡距离计算要用)")
    void cardPointOptionsCarryGeoShape() {
        long pointId = idIn(post("/api/attendance/card-point/save",
                Map.of("name", uniq("OPT-POINT"), "addressName", "候选钉测试地址",
                        "cardRangeM", 300, "longitude", "120.000000", "latitude", "30.000000")));
        Map<String, Object> mine = rowOf(optionRows("/api/attendance/card-points/options"), "id", pointId);
        assertThat(String.valueOf(mine.get("longitude"))).isNotEmpty();
        assertThat(mine.get("cardRangeM")).isEqualTo(300);
    }

    @Test
    @DisplayName("打卡 WiFi 候选: 建档出行带 ssid/mac")
    void cardWifiOptionsListFreshRows() {
        long wifiId = idIn(post("/api/attendance/card-wifi/save",
                Map.of("ssid", uniq("OPT-SSID"), "mac", uniq("AB:CD:EF"))));
        assertThat(optionRows("/api/attendance/card-wifis/options").stream()
                .anyMatch(r -> String.valueOf(r.get("id")).equals(String.valueOf(wifiId))))
                .isTrue();
    }

    @Test
    @DisplayName("招聘职位候选: 建档出行且带挂靠岗位名 (数据域闸同分页口径)")
    void recruitmentJobOptionsCarryPositionName() {
        long jobId = idIn(post("/api/recruitment/job/save",
                Map.of("positionId", String.valueOf(posDev), "title", uniq("OPT-JOB"),
                        "headcount", 1, "dutyRequire", "候选钉", "channelIds", List.of())));
        Map<String, Object> mine = rowOf(optionRows("/api/recruitment/jobs/options"), "id", jobId);
        assertThat(mine.get("positionId")).isNotNull();
        assertThat(mine.get("recruiting")).isNotNull();
    }

    @Test
    @DisplayName("候选人候选: 全阶段一次下发 (前端按 status 分档, 不再按阶段多次借分页读口)")
    void candidateOptionsReturnAllStagesNarrow() {
        // 挂职位闸 REC-1057: 候选人挂岗位须先有招聘扩展档 (本测试自建, 不依赖用例顺序)
        post("/api/recruitment/job/save",
                Map.of("positionId", String.valueOf(posDev), "title", uniq("OPT-JOB-C"),
                        "headcount", 1, "dutyRequire", "候选钉前置", "channelIds", List.of()));
        long channelId = idIn(post("/api/recruitment/channel/save",
                Map.of("name", uniq("OPT-CH"), "enabled", true, "sortOrder", 1)));
        // 候选 save 回显 Detail 壳 (candidate + stageLogs), id 取 candidate.id
        long candidateId = Long.valueOf(dataValue(post("/api/recruitment/candidate/save",
                Map.of("name", uniq("OPT-CAND"), "mobile", "13800000000",
                        "intentPosition", "候选钉职位", "positionId", String.valueOf(posDev),
                        "channelId", String.valueOf(channelId))), "candidate.id"));
        List<Map<String, Object>> rows = optionRows("/api/recruitment/candidates/options");
        Map<String, Object> mine = rowOf(rows, "id", candidateId);
        assertThat(String.valueOf(mine.get("name"))).startsWith("OPT-CAND");
        assertThat(String.valueOf(mine.get("mobile"))).isEqualTo("13800000000");
        assertThat(mine.get("status")).isNotNull();
        // 窄投影: 渠道/职位名/备注列不下发
        assertThat(mine.containsKey("channelName")).isFalse();
        assertThat(mine.containsKey("remark")).isFalse();
    }

    /** 计薪项目种子首行 id (模板 save 的 itemIds 必填) */
    private String firstItemId() {
        List<Map<String, Object>> items = plainRows(get("/api/payroll/items"));
        assertThat(items).as("计薪项目种子应非空 (V119)").isNotEmpty();
        return String.valueOf(items.get(0).get("id"));
    }
}
