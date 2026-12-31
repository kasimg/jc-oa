package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 经营总览/多维分析集成测试夹具 (operating-accounts ticket 08):
 * 复用项目全期预估+费用+报销+台账全套夹具, 补经营读口帮手 (overview/summary/analysis)。
 */
@SuppressWarnings("unchecked")
abstract class OperatingTestSupport extends ProjectForecastTestSupport {

    protected static final String OVERVIEW = "/api/operatingOverview";
    protected static final String SUMMARY = "/api/operatingSummary";
    protected static final String ANALYSIS = "/api/operatingAnalysis";

    protected List<Map<String, Object>> overviewRows(String session, String query) {
        String path = OVERVIEW + (query == null || query.isEmpty() ? "" : "?" + query);
        String body = getAs(session, path);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        return rows == null ? null : (List<Map<String, Object>>) rows;
    }

    protected Map<String, Object> overviewRow(String session, String query, String proj) {
        List<Map<String, Object>> rows = overviewRows(session, query);
        assertThat(rows).as("overview rows for " + query).isNotNull();
        return rows.stream().filter(r -> proj.equals(r.get("proj"))).findFirst()
                .orElseThrow(() -> new AssertionError("缺经营总览行 " + proj + " got " + rows));
    }

    protected Map<String, Object> summaryOf(String session, String query) {
        String path = SUMMARY + (query == null || query.isEmpty() ? "" : "?" + query);
        String body = getAs(session, path);
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows");
    }

    protected List<Map<String, Object>> analysisRows(String session, String query) {
        String path = ANALYSIS + (query == null || query.isEmpty() ? "" : "?" + query);
        String body = getAs(session, path);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        return rows == null ? null : (List<Map<String, Object>>) rows;
    }

    protected Map<String, Object> analysisRow(String session, String query, String dimKey) {
        List<Map<String, Object>> rows = analysisRows(session, query);
        assertThat(rows).as("analysis rows for " + query).isNotNull();
        return rows.stream().filter(r -> dimKey.equals(r.get("dimKey"))).findFirst()
                .orElseThrow(() -> new AssertionError("缺分析行 " + dimKey + " got " + rows));
    }

    /** 财务基线会话 (全量数据范围, 金额可见) */
    protected String operatingFinance(String username) {
        return baseSession(username, "经营财务", "finance", "[\"act:project.tab.all\"]", 1);
    }

    /** 当前测试内的供应商侧结算申请+明细 (已结算) */
    protected void seedSettledApply(long applyId, String code, long supId, String supName,
            long projectId, String month, String amount) {
        insertApply(applyId, code, supId, supName, projectId, month, 5, 1, "镇江嘉创", 3, amount);
        insertLine(applyId, "语音转写", "条", "1", amount, amount, "0");
    }

    protected Map<String, Object> metricsOf(Map<String, Object> row, String key) {
        return (Map<String, Object>) row.get(key);
    }

    protected Map<String, Object> forecastOf(Map<String, Object> row) {
        return (Map<String, Object>) row.get("forecast");
    }
}
