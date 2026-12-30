package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算授权财务与含税总额验收帮助器 (operating-accounts ticket 01):
 * 财务角色账号/显式项目授权夹具、含税总额保存体、台账/聚应收读取。
 */
@SuppressWarnings("unchecked")
abstract class SettleCustomerFinanceTestSupport extends ReconDiffTestSupport {

    protected static final String FIN_GRANTED_NICK = "授权财务甲";
    protected static final String FIN_PLAIN_NICK = "未授权财务乙";
    protected static final String FIN_POINTS = "[\"act:reconcile.explain\",\"act:reconcile.confirm\"]";

    /** 建财务基线角色账号 (未授权), 返回会话 */
    protected String financeSession(String username, String nickname, String roleKey, String points) {
        return reconRole(username, nickname, roleKey, "finance", 1, points);
    }

    /** 为财务账号插入项目级显式客户结算授权 */
    protected void grantFinance(long projectId, String username, String nickname) {
        Long uid = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        assertThat(uid).as("缺财务账号 " + username).isNotNull();
        jdbc.update("""
                insert into settle_customer_finance_grant
                    (project_id, user_id, user_name, granted_by, granted_by_name)
                values (?, ?, ?, ?, ?)
                """, projectId, uid, nickname, smokeUserId, SMOKE_NAME);
    }

    /** 明细模式保存体 (attributionMonth 显式指定, 验证人工归属月) */
    protected Map<String, Object> detailBody(String project, String month, String startOn,
            String endOn, List<Map<String, Object>> lines, Long recordId, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", project);
        body.put("attributionMonth", month);
        body.put("startOn", startOn);
        body.put("endOn", endOn);
        body.put("mode", "detail");
        body.put("lines", lines);
        if (recordId != null) {
            body.put("recordId", recordId);
            Integer version = customerVersion(recordId);
            if (version != null) {
                body.put("version", version);
            }
        }
        if (reason != null) {
            body.put("reason", reason);
        }
        return body;
    }

    /** 含税总额模式保存体 (lines 一并提交用于验证不叠加/不反推) */
    protected Map<String, Object> grossBody(String project, String month, String startOn,
            String endOn, Object grossTotal, List<Map<String, Object>> lines, Long recordId,
            String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", project);
        body.put("attributionMonth", month);
        body.put("startOn", startOn);
        body.put("endOn", endOn);
        body.put("mode", "gross");
        if (grossTotal != null) {
            body.put("grossTotal", grossTotal);
        }
        if (lines != null) {
            body.put("lines", lines);
        }
        if (recordId != null) {
            body.put("recordId", recordId);
            Integer version = customerVersion(recordId);
            if (version != null) {
                body.put("version", version);
            }
        }
        if (reason != null) {
            body.put("reason", reason);
        }
        return body;
    }

    /** 台账行 (GET /api/reconcileLedger?month=) */
    protected Map<String, Object> ledgerRow(String session, String project, String month) {
        String body = getAs(session, "/api/reconcileLedger?month=" + month
                + "&project=" + project);
        assertThat(code(body)).as(body).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        return rows.stream().filter(r -> project.equals(r.get("proj")))
                .findFirst().orElseThrow(() -> new AssertionError("缺台账行 " + project + " got " + rows));
    }

    protected Map<String, Object> bizSummary(String session, String project, String month) {
        String body = getAs(session, "/api/settleBizSummary?project=" + project + "&month=" + month);
        assertThat(code(body)).as(body).isEqualTo("OK");
        return rowsOf(body);
    }
}
