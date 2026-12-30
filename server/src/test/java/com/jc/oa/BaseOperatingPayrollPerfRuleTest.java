package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基地项目绩效规则 CRUD、b=0 边界、append-only 变更日志与权限/跨基地隔离集成测试 (V465 ticket 08).
 */
@Tag("data-safety")
class BaseOperatingPayrollPerfRuleTest extends BaseOperatingPayrollTestSupport {

    private static final String RULES_URL = PREFIX + "/perf-rules" + PARAM_BASE_ID;
    private static final String RULE_LOGS_URL = PREFIX + "/perf-rule-logs" + PARAM_BASE_ID;
    private static final String RULE_SAVE_URL = PREFIX + "/perf-rule/save" + PARAM_BASE_ID;
    private static final String RULE_DELETE_URL = PREFIX + "/perf-rule/delete" + PARAM_BASE_ID;

    private long detailA1;
    private long detailA2;

    @BeforeEach
    void setupPerfRulePricing() {
        toggleOperating(baseA, true);
        toggleOperating(baseB, true);
        cleanPerfRuleFixtures();
        long projectId = bopJdbc.queryForObject("select id from prj_project where code = ?", Long.class, PROJECT_CODE);
        bopJdbc.update("insert into prj_customer_pricing (project_id, data_type, unit, sort_no) "
                + "values (?, '语音转写', '条', 1)", projectId);
        long cpId = bopJdbc.queryForObject(
                "select id from prj_customer_pricing where project_id = ? and deleted = false limit 1",
                Long.class, projectId);
        bopJdbc.update("insert into prj_pricing_line (project_id, stage, customer_pricing_id, sort_no) "
                + "values (?, '标注', ?, 1)", projectId, cpId);
        long lineId = bopJdbc.queryForObject(
                "select id from prj_pricing_line where project_id = ? and deleted = false limit 1",
                Long.class, projectId);
        bopJdbc.update("""
                insert into prj_pricing (project_id, parent_line_id, customer_pricing_id, supplier_id,
                    data_type, unit, stage, sort_no, disabled)
                values (?, ?, ?, null, '语音转写', '条', '标注', 1, false),
                       (?, ?, ?, null, '视频标注', '帧', '质检', 2, false)
                """, projectId, lineId, cpId, projectId, lineId, cpId);
        List<Long> detailIds = bopJdbc.queryForList(
                "select id from prj_pricing where project_id = ? and deleted = false order by sort_no asc",
                Long.class, projectId);
        detailA1 = detailIds.get(0);
        detailA2 = detailIds.get(1);
        bopJdbc.update("insert into prj_pricing_base (project_id, execution_detail_id, base_id, "
                + "customer_pricing_id, ap_price, sort_no) values (?, ?, ?, ?, 0.50, 1), (?, ?, ?, ?, 0.20, 2)",
                projectId, detailA1, baseA, cpId, projectId, detailA2, baseA, cpId);
    }

    @AfterEach
    void cleanPerfRuleFixtures() {
        cleanTables("base_payroll_perf_snapshot", "base_perf_rule_log", "base_perf_rule");
        for (String t : List.of("prj_pricing_base", "prj_pricing", "prj_pricing_line", "prj_customer_pricing")) {
            bopJdbc.update("delete from " + t + " where project_id in (select id from prj_project where code = ?)",
                    PROJECT_CODE);
        }
    }

    @Test
    void crud_allowsZeroBasePerf_logsBeforeAfter_andEnforcesIsolation() {
        List<Map<String, Object>> initRows = rowList(fetchAs(RULES_URL + baseA, cookiePayrollA));
        assertThat(initRows).hasSize(2).allSatisfy(r -> assertThat(r.get("configured")).isEqualTo(false));

        String ruleId = createRuleZeroBasePerf();
        assertDuplicateCreateRejected();
        updateRuleAndVerifyLogs(ruleId);
        verifyCrossBaseAndPointIsolation();
        deleteAndRecreateRule(ruleId);
    }

    private String createRuleZeroBasePerf() {
        String resp = postAs(cookiePayrollA, RULE_SAVE_URL + baseA, Map.of(
                "pricingDetailId", String.valueOf(detailA1), "cycleType", "DAILY",
                "floorQty", 100, "basePerf", 0, "overUnitPrice", "0.5", "reason", "首次配置按日规则"));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(JsonPath.<Integer>read(resp, "$.data.version")).isEqualTo(1);
        assertThat(new BigDecimal(String.valueOf(JsonPath.<Object>read(resp, "$.data.basePerf"))))
                .isEqualByComparingTo("0");
        return String.valueOf(JsonPath.<Object>read(resp, "$.data.id"));
    }

    private void assertDuplicateCreateRejected() {
        String dupResp = postAs(cookiePayrollA, RULE_SAVE_URL + baseA, Map.of(
                "pricingDetailId", String.valueOf(detailA1), "cycleType", "MONTHLY",
                "floorQty", 50, "basePerf", 10, "overUnitPrice", "0.2"));
        assertThat(code(dupResp)).isNotEqualTo("OK");
    }

    private void updateRuleAndVerifyLogs(String ruleId) {
        String updateResp = postAs(cookiePayrollA, RULE_SAVE_URL + baseA, Map.of(
                "id", ruleId, "pricingDetailId", String.valueOf(detailA1), "cycleType", "MONTHLY",
                "floorQty", 120, "basePerf", 20, "overUnitPrice", "0.55", "reason", "调整为按月"));
        assertThat(code(updateResp)).as(updateResp).isEqualTo("OK");
        assertThat(JsonPath.<Integer>read(updateResp, "$.data.version")).isEqualTo(2);

        List<Map<String, Object>> logs = rowList(
                fetchAs(RULE_LOGS_URL + baseA + "&pricingDetailId=" + detailA1, cookiePayrollA));
        assertThat(logs).hasSize(2);
        assertThat(logs.get(0).get("action")).isEqualTo("UPDATE");
        assertThat(logs.get(0).get("beforeCycleType")).isEqualTo("DAILY");
        assertThat(logs.get(0).get("afterCycleType")).isEqualTo("MONTHLY");
        assertThat(new BigDecimal(String.valueOf(logs.get(0).get("beforeBasePerf")))).isEqualByComparingTo("0");
        assertThat(new BigDecimal(String.valueOf(logs.get(0).get("afterBasePerf")))).isEqualByComparingTo("20");
        assertThat(logs.get(1).get("action")).isEqualTo("CREATE");
    }

    private void verifyCrossBaseAndPointIsolation() {
        assertThat(code(fetchAs(RULES_URL + baseB, cookiePayrollA))).isEqualTo("BASEOP-1001");
        assertThat(code(fetchAs(RULES_URL + baseA, cookieViewOnly))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs(RULES_URL + baseA, cookiePayConfirm))).isEqualTo("BASEOP-1007");
        assertThat(statusOf(cookieViewOnly, RULE_SAVE_URL + baseA, Map.of(
                "pricingDetailId", String.valueOf(detailA2), "cycleType", "DAILY",
                "floorQty", 10, "basePerf", 5, "overUnitPrice", "0.1"))).isEqualTo(403);
    }

    private void deleteAndRecreateRule(String ruleId) {
        assertThat(code(postAs(cookiePayrollA, RULE_DELETE_URL + baseA, Map.of(
                "id", ruleId, "reason", "停用旧规则")))).isEqualTo("OK");
        assertThat(code(postAs(cookiePayrollA, RULE_SAVE_URL + baseA, Map.of(
                "pricingDetailId", String.valueOf(detailA1), "cycleType", "DAILY",
                "floorQty", 100, "basePerf", 20, "overUnitPrice", "0.50", "reason", "重新配置"))))
                .isEqualTo("OK");
    }
}
