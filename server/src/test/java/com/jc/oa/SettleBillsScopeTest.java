package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数据域页签权限 · 结算单并集裁行与催促记录整键不发 (docs/任务计划-数据域页签权限-2026-12-17.md §3.1):
 * settleBills 移出 MINE_DROP_KEYS 改走 RowProjectIdsView 项目并集 (一单挂多申请, 任一可见即出;
 * 无申请/无项目不命中; projectIds 不上 wire); urgeLogs 留 DROP, mine 角色仍整键不发 rows=null。
 */
@Tag("data-safety")
public class SettleBillsScopeTest extends SettleTestSupport {

    private static final String PW = "SettleBills123";
    private static final String PM_NAME = "结算单PM白慧娟";
    private static final String OTHER_PM = "结算单PM沈枭雄";

    private String pmCookie;

    @BeforeEach
    void seedBillsFixture() {
        insertProject(9102, "PRJ-S-A", "Alpha 并集项目甲", PM_NAME, SMOKE_NAME);
        insertProject(9103, "PRJ-S-B", "并集项目乙", OTHER_PM, SMOKE_NAME);
        insertSup(9101, "并集供应商", "联系人", "4402****9101");
        insertApply(9301, "SA-2609-101", 9101, "并集供应商", 9102, "2026-09", 5, 1, "镇江嘉创", 3, "100");
        insertApply(9302, "SA-2609-102", 9101, "并集供应商", 9103, "2026-09", 5, 1, "镇江嘉创", 3, "100",
                null, "乙方发起人");
        insertApply(9303, "SA-2609-103", 9101, "并集供应商", 9102, "2026-09", 5, 1, "镇江嘉创", 3, "100",
                null, "甲方发起人");
        insertApply(9304, "SA-2609-104", 9101, "并集供应商", 9103, "2026-09", 5, 1, "镇江嘉创", 3, "100");
        insertBill(9401, "SB-S-9401", 9101, "并集供应商", "2026-09", "100", "100", "0", 2, null, "E2-4");
        insertBillApply(9401, 9301);
        insertBill(9402, "SB-S-9402", 9101, "并集供应商", "2026-10", "100", "100", "0", 2, null, "E2-4");
        insertBillApply(9402, 9304);
        insertBill(9403, "SB-S-9403", 9101, "并集供应商", "2026-11", "100", "100", "0", 2, null, "E2-4");
        insertBillApply(9403, 9302);
        insertBillApply(9403, 9303);
        insertBill(9404, "SB-S-9404", 9101, "并集供应商", "2026-12", "100", "100", "0", 2, null, "E2-4");
        jdbc.update("""
                insert into settle_urge_log (code, month, target, channels, note, operator_name, created_at)
                values ('UG-SCOPE-901', '2026-09', 'S-9101', '["站内消息"]', '催办', ?, now())
                """, SMOKE_NAME);
        pmCookie = login(bindRole("settle_bs_pm_u", PM_NAME, "settle_bs_pm_r", "pm", 5,
                "[\"act:settle.tab.record\",\"act:project.tab.pm\"]"));
    }

    @Test
    @DisplayName("无 settle.bill.biz/all 权限点的 pm 读 settleBills 按项目页签可见项目并集裁行; all 角色全量可见")
    @SuppressWarnings("unchecked")
    void settleBillsTrimmedByProjectUnion() {
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/settleBills", pmCookie)).read("$.data.rows");
        assertThat(rows.stream().map(r -> String.valueOf(r.get("id"))).toList())
                .containsExactlyInAnyOrder("SB-S-9401", "SB-S-9403");
        // all 角色全量对照 (4 单全在)
        List<Map<String, Object>> all = JsonPath.parse(get("/api/settleBills", cookie)).read("$.data.rows");
        assertThat(all).hasSize(4);
        assertThat(all.get(0)).doesNotContainKey("projectIds");
    }

    @Test
    @DisplayName("urgeLogs 零漂移: 无 act:project.tab.all 的 pm 整键 rows=null; all 角色照发")
    void urgeLogsStillDroppedForMine() {
        assertThat(JsonPath.<Object>read(get("/api/urgeLogs", pmCookie), "$.data.rows")).isNull();
        assertThat(JsonPath.<List<Object>>read(get("/api/urgeLogs", cookie), "$.data.rows")).isNotEmpty();
    }

    @Test
    @DisplayName("结算单导出: 持 act:settle.bill.biz 按本人商务负责项目裁单, 供应商会话 AUTH-403")
    void billExportScopedToVisibleProjectsAndRejectsSupplier() throws Exception {
        jdbc.update("update prj_project set biz_owner = ?, biz_owners = ?::jsonb where id = 9102",
                PM_NAME, "[\"" + PM_NAME + "\"]");
        String scoped = login(bindRole("settle_exp_pm", PM_NAME, "settle_exp_pm_r", "business", 5,
                "[\"act:bill.note\",\"act:settle.bill.biz\",\"act:project.tab.biz\"]"));
        assertThat(exportedCodes(scoped, Map.of())).containsExactlyInAnyOrder("SB-S-9401", "SB-S-9403");
        String supplier = login(bindRole("settle_exp_sup", "导出供应商", "settle_exp_sup_r",
                "supplier", 1, "[\"act:bill.note\"]"));
        ResponseEntity<byte[]> supResp = exportAs(supplier, Map.of());
        assertThat(supResp.getStatusCode().value()).isEqualTo(200);
        assertThat(code(new String(supResp.getBody(), java.nio.charset.StandardCharsets.UTF_8)))
                .isEqualTo("AUTH-403");
    }

    @Test
    @DisplayName("按项目与发起人导出时仅使用可见关联申请 (持 act:settle.bill.biz)")
    void billExportSearchUsesOnlyVisibleApplies() throws Exception {
        jdbc.update("update prj_project set biz_owner = ?, biz_owners = ?::jsonb where id = 9102",
                PM_NAME, "[\"" + PM_NAME + "\"]");
        String scoped = login(bindRole("settle_exp_pm", PM_NAME, "settle_exp_pm_r", "business", 5,
                "[\"act:bill.note\",\"act:settle.bill.biz\",\"act:project.tab.biz\"]"));
        assertThat(exportedCodes(scoped, Map.of("kw", "　alpha  ")))
                .containsExactlyInAnyOrder("SB-S-9401", "SB-S-9403");
        assertThat(exportedCodes(scoped, Map.of("kw", "甲方发起人"))).containsExactly("SB-S-9403");
        assertThat(exportedCodes(scoped, Map.of("kw", "并集项目乙"))).isEmpty();
        assertThat(exportedCodes(scoped, Map.of("kw", "乙方发起人"))).isEmpty();
        assertThat(exportedCodes(cookie, Map.of("kw", "乙方发起人"))).containsExactly("SB-S-9403");
        assertThat(exportedCodes(scoped, Map.of("kw", "alpha 甲方"))).isEmpty();
    }

    private List<String> exportedCodes(String session, Map<String, Object> body) throws Exception {
        ResponseEntity<byte[]> resp = exportAs(session, body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(resp.getBody()))) {
            Sheet detail = wb.getSheet("明细");
            List<String> codes = new ArrayList<>();
            DataFormatter fmt = new DataFormatter();
            for (int r = 1; r <= detail.getLastRowNum(); r++) {
                Row row = detail.getRow(r);
                String code = row == null ? "" : fmt.formatCellValue(row.getCell(0));
                if (!code.isEmpty()) {
                    codes.add(code);
                }
            }
            return codes;
        }
    }

    private ResponseEntity<byte[]> exportAs(String session, Map<String, Object> body) {
        return rest.exchange("/api/settle/bill-export", HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), byte[].class);
    }

    // ---------- 夹具 ----------

    private String bindRole(String username, String nickname, String roleKey, String base,
            int dataScope, String pointsJson) {
        Long uid = ensureUser(username, nickname, PW);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)",
                roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 994, ?, 0, false)", roleKey, roleKey, dataScope);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                "{\"base\":\"" + base + "\",\"points\":" + pointsJson + "}", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return username;
    }

    private String login(String username) {
        return loginSession(username, PW);
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
