package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 经营看板联动与交互后端验收 (ticket 09):
 * 经营核算状态筛选在总览/汇总/分析/导出同一口径; 个人保存视图按会话用户隔离;
 * 导出与当前视图筛选、金额口径、字段可见范围一致, 跨权限导出不泄露客户价格与项目利润.
 */
@SuppressWarnings("unchecked")
class OperatingBoardTest extends OperatingTestSupport {

    private static final String RUNNING = "PRJ-OP-BOARD-RUN";
    private static final String DONE = "PRJ-OP-BOARD-DONE";

    @BeforeEach
    void seedBase() {
        insertSup(9101, "看板供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9111, RUNNING, "经营中项目", PM_NICK, BIZ_NICK, "1", null, "数据标注");
        ledgerProjectAs(9112, DONE, "已完工项目", PM_NICK, BIZ_NICK, "1", null, "数据标注");
        assertOk(savePeriod(cookie, RUNNING, "2026-11", "2026-11-01", "2026-11-30", lineOf(1000)));
        assertOk(savePeriod(cookie, DONE, "2026-11", "2026-11-01", "2026-11-30", lineOf(2000)));
        seedSettledApply(9301, "SA-2611-BRDR", 9101, "看板供应商甲", 9111, "2026-11", "400");
        seedSettledApply(9302, "SA-2611-BRDD", 9101, "看板供应商甲", 9112, "2026-11", "500");
        assertOk(setOriginal(RUNNING, "revenue", "3000", "收入预算"));
        assertOk(setOriginal(DONE, "revenue", "4000", "收入预算"));
        jdbc.update("update prj_project set status = 2 where id = 9112");
        assertOk(confirmItem(DONE, "revenue", "收入已确认"));
        assertOk(confirmItem(DONE, "supplier_cost", "成本已确认"));
        assertOk(confirmItem(DONE, "other_expense", "无其他费用"));
    }

    @Test
    void savedViewsArePersonalAndSupportRenameDelete() {
        String a = baseSession("op_view_a", "经营视图甲", "finance",
                "[\"act:operating.view\"]", 1);
        String b = baseSession("op_view_b", "经营视图乙", "finance",
                "[\"act:operating.view\"]", 1);
        Map<String, Object> filters = Map.of("periodType", "month", "month", "2026-11",
                "owner", BIZ_NICK, "accountingState", "running");
        String saved = postAs(a, "/api/operatingView/save",
                Map.of("name", "我的11月视图", "filters", filters));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        String id = JsonPath.parse(saved).read("$.data.id");
        assertThat(id).isNotBlank();

        List<Map<String, Object>> aList = savedViews(a);
        assertThat(aList).hasSize(1);
        assertThat(aList.get(0)).containsEntry("name", "我的11月视图");
        assertThat((Map<String, Object>) aList.get(0).get("filters"))
                .containsEntry("month", "2026-11").containsEntry("accountingState", "running");
        assertThat(savedViews(b)).isEmpty();

        assertThat(code(postAs(a, "/api/operatingView/save",
                Map.of("name", "我的11月视图", "filters", filters)))).isNotEqualTo("OK");
        String renamed = postAs(a, "/api/operatingView/save",
                Map.of("id", id, "name", "改名后的视图", "filters", filters));
        assertThat(code(renamed)).as(renamed).isEqualTo("OK");
        assertThat(savedViews(a)).extracting(r -> r.get("name")).containsExactly("改名后的视图");

        assertThat(code(postAs(b, "/api/operatingView/delete", Map.of("id", id))))
                .isEqualTo("AUTH-403");
        assertThat(savedViews(a)).hasSize(1);
        assertThat(code(postAs(a, "/api/operatingView/delete", Map.of("id", id))))
                .isEqualTo("OK");
        assertThat(savedViews(a)).isEmpty();

        assertViewWriteDenied();
    }

    private void assertViewWriteDenied() {
        Map<String, Object> filters = Map.of("periodType", "month", "month", "2026-11");
        String noPoint = baseSession("op_view_nopoint", "无点用户", "finance", "[]", 1);
        assertThat(statusPost(noPoint, "/api/operatingView/save",
                Map.of("name", "x", "filters", filters))).isEqualTo(403);
        String supplier = baseSession("op_view_sup", "供应商视图", "supplier", "[]", 1);
        assertThat(statusPost(supplier, "/api/operatingView/save",
                Map.of("name", "x", "filters", filters))).isEqualTo(403);
    }

    @Test
    void exportMatchesFiltersAndHidesCustomerSideForRestrictedRole() throws Exception {
        String fin = baseSession("op_export_fin", "导出财务", "finance",
                "[\"act:operating.export\",\"act:project.tab.all\"]", 1);
        ResponseEntity<byte[]> resp = operatingExport(fin, Map.of("view", "overview",
                "periodType", "month", "month", "2026-11", "accountingState", "completed"));
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody()[0]).isEqualTo((byte) 'P');
        String text = xlsxText(resp.getBody());
        assertThat(text).contains("已完工项目", "2,000").doesNotContain("经营中项目");

        String pm = baseSession("op_export_pm", PM_NICK, "pm",
                "[\"act:operating.export\",\"act:project.tab.pm\"]", 5);
        ResponseEntity<byte[]> pmResp = operatingExport(pm, Map.of("view", "projectPnl",
                "dimension", "project", "periodType", "month", "month", "2026-11"));
        assertThat(pmResp.getStatusCode().value()).isEqualTo(200);
        String pmText = xlsxText(pmResp.getBody());
        assertThat(pmText).doesNotContain("项目应收", "项目结余", "收入最新预计", "预计结余",
                "2,000.00", "1,000.00");
        // 汇总页必须按 operatingOverview 的 hiddenColumns 裁列, 不能拿 operatingAnalysis 壳漏导出总览隐藏字段
        assertThat(pmText).doesNotContain("收入原预计", "收入已确认", "收入剩余预估",
                "待归属费用", "公司公共费用", "4,000");
        assertThat(pmText).contains("供应商应付", "500.00");

        String noPoint = baseSession("op_export_nopoint", "无导出点", "finance", "[]", 1);
        assertThat(statusPost(noPoint, "/api/operating/export",
                Map.of("view", "overview", "month", "2026-11"))).isEqualTo(403);
    }

    private List<Map<String, Object>> savedViews(String session) {
        String body = getAs(session, "/api/operatingSavedViews");
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows", List.class);
    }

    private int statusPost(String session, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class).getStatusCode().value();
    }

    private ResponseEntity<byte[]> operatingExport(String session, Map<String, Object> body) {
        return rest.exchange("/api/operating/export", HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), byte[].class);
    }

    private static String xlsxText(byte[] bytes) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            StringBuilder sb = new StringBuilder();
            DataFormatter fmt = new DataFormatter();
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sheet = wb.getSheetAt(s);
                for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) {
                        continue;
                    }
                    for (int c = 0; c < row.getLastCellNum(); c++) {
                        sb.append(fmt.formatCellValue(row.getCell(c))).append('\t');
                    }
                    sb.append('\n');
                }
            }
            return sb.toString();
        }
    }

    @Test
    void accountingStateFilterAppliesToOverviewSummaryAndAnalysis() {
        List<Map<String, Object>> running = overviewRows(cookie, "month=2026-11&accountingState=running");
        assertThat(running).extracting(r -> r.get("proj")).containsExactly(RUNNING);
        List<Map<String, Object>> done = overviewRows(cookie, "month=2026-11&accountingState=completed");
        assertThat(done).extracting(r -> r.get("proj")).containsExactly(DONE);

        Map<String, Object> sumDone = summaryOf(cookie, "month=2026-11&accountingState=completed");
        assertThat(sumDone).containsEntry("projectCount", 1);
        assertThat(metricsOf(sumDone, "period")).containsEntry("projectReceivable", "2000.00");
        Map<String, Object> sumRunning = summaryOf(cookie, "month=2026-11&accountingState=running");
        assertThat(metricsOf(sumRunning, "period")).containsEntry("projectReceivable", "1000.00");

        List<Map<String, Object>> anaDone = analysisRows(cookie,
                "view=projectPnl&dimension=project&month=2026-11&accountingState=completed");
        assertThat(anaDone).extracting(r -> r.get("proj")).containsExactly(DONE);
        List<Map<String, Object>> anaRunning = analysisRows(cookie,
                "view=projectPnl&dimension=project&month=2026-11&accountingState=running");
        assertThat(anaRunning).extracting(r -> r.get("proj")).containsExactly(RUNNING);
        List<Map<String, Object>> suppliers = analysisRows(cookie,
                "view=supplierSpend&dimension=supplier&month=2026-11&accountingState=running");
        assertThat(metricsOf(suppliers.get(0), "current")).containsEntry("supplierPayable", "400.00");

        String bad = getAs(cookie, OVERVIEW + "?month=2026-11&accountingState=unknown");
        assertThat(code(bad)).isEqualTo("STL-0005");
    }
}
