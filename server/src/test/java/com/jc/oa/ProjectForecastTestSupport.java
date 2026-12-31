package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目全期预估与经营核算集成测试夹具 (operating-accounts ticket 07):
 * 在费用/报销/结算全套夹具上补预估读口、原预估/剩余调整/核算确认写端点帮手与本域表清理。
 */
@SuppressWarnings("unchecked")
abstract class ProjectForecastTestSupport extends ExpenseTestSupport {

    protected static final String FORECAST = "/api/projectForecast";
    protected static final String ORIGINAL = "/api/projectForecast/original";
    protected static final String REMAINING = "/api/projectForecast/remaining";
    protected static final String CONFIRM = "/api/projectForecast/confirm";

    @BeforeEach
    @AfterEach
    void cleanForecastTables() {
        cleanTables("prj_accounting_snapshot", "prj_accounting_confirm",
                "prj_forecast_adjustment", "prj_forecast_original");
        resetSequence("prj_accounting_snapshot");
        resetSequence("prj_accounting_confirm");
        resetSequence("prj_forecast_adjustment");
        resetSequence("prj_forecast_original");
    }

    /** 有权维护预估的经办人会话 (财务基线 + projectForecast.edit + project.tab.all) */
    protected String forecastEditor(String username, String nickname) {
        return baseSession(username, nickname, "finance",
                "[\"act:projectForecast.edit\",\"act:project.tab.all\"]", 1);
    }

    protected String forecastRaw(String session, String project) {
        String body = getAs(session, FORECAST + "?project=" + project);
        assertThat(code(body)).as(body).isEqualTo("OK");
        return body;
    }

    protected Map<String, Object> forecastRow(String session, String project) {
        String body = forecastRaw(session, project);
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        assertThat(rows).as("forecast rows for " + project).isNotNull().isNotEmpty();
        return rows.get(0);
    }

    protected List<Map<String, Object>> forecastRowsOf(String session, String query) {
        String body = getAs(session, FORECAST + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        return rows == null ? null : (List<Map<String, Object>>) rows;
    }

    protected String originalBody(String project, String kind, String amount, Boolean unknown,
            String basis) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", project);
        body.put("kind", kind);
        if (amount != null) {
            body.put("amount", amount);
        }
        if (unknown != null) {
            body.put("unknown", unknown);
        }
        body.put("basis", basis);
        return postAs(editorSession(), ORIGINAL, body);
    }

    protected String setOriginal(String project, String kind, String amount, String basis) {
        return originalBody(project, kind, amount, false, basis);
    }

    protected String setOriginalUnknown(String project, String kind, String basis) {
        return originalBody(project, kind, null, true, basis);
    }

    protected String adjustRemaining(String project, String kind, String amount, String basis) {
        return remainingBody(project, kind, amount, false, basis);
    }

    protected String adjustRemainingUnknown(String project, String kind, String basis) {
        return remainingBody(project, kind, null, true, basis);
    }

    private String remainingBody(String project, String kind, String amount, Boolean unknown,
            String basis) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", project);
        body.put("kind", kind);
        if (amount != null) {
            body.put("amount", amount);
        }
        if (unknown != null) {
            body.put("unknown", unknown);
        }
        body.put("basis", basis);
        return postAs(editorSession(), REMAINING, body);
    }

    protected String confirmItem(String project, String item, String basis) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", project);
        body.put("item", item);
        body.put("basis", basis);
        return postAs(editorSession(), CONFIRM, body);
    }

    /** 当前维护预估的经办人会话 (每例用固定账号, 角色载体复用) */
    protected String editorSession() {
        return forecastEditor("forecast_editor", "预估经办");
    }

    /** 给项目直插一条已结算供应商申请 (不经 API 钩子; 只用于构造只读事实) */
    protected void seedSettledSupplierCost(String projectCode, long projectId, long supId,
            String supName, String applyCode, String period, String amount) {
        insertSup(supId, supName, "张三", "4402****" + supId);
        jdbc.update("update sup_contact set phone = '1380000" + supId + "' where supplier_id = ?",
                supId);
        insertApply(supId + 200, applyCode, supId, supName, projectId, period, 5, 1,
                "镇江嘉创", 3, amount);
        insertLine(supId + 200, "语音转写", "条", "1", amount, amount, "0");
    }

    protected List<Map<String, Object>> accountingTimeline(String session, String project) {
        String body = getAs(session, "/api/bizTimeline?project=" + project
                + "&docType=project_accounting");
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows", List.class);
    }
}
