package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 客户结算期集成测试帮助器 (ticket 03): 请求体构造 / 周期/期明细读取 / 时间线读取。 */
@SuppressWarnings("unchecked")
abstract class SettleCustomerPeriodTestSupport extends SettleCustomerTestSupport {

    protected static final String SAVE_URL = "/api/settle/customer-save";
    protected static final String CYCLE_URL = "/api/settle/customer-cycle-save";

    protected String savePeriod(String session, String project, String month, String startOn,
            String endOn, List<Map<String, Object>> lines) {
        return savePeriod(session, project, month, startOn, endOn, lines, null, null, null);
    }

    protected String savePeriod(String session, String project, String month, String startOn,
            String endOn, List<Map<String, Object>> lines, Long recordId, Integer explicitVersion,
            String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", project);
        body.put("month", month);
        if (startOn != null) {
            body.put("startOn", startOn);
        }
        if (endOn != null) {
            body.put("endOn", endOn);
        }
        body.put("lines", lines);
        if (recordId != null) {
            body.put("recordId", recordId);
            Integer version = explicitVersion != null ? explicitVersion : customerVersion(recordId);
            if (version != null) {
                body.put("version", version);
            }
        }
        if (reason != null) {
            body.put("reason", reason);
        }
        return postAs(session, SAVE_URL, body);
    }

    /** 升级前存量结算期头行直插 (legacy_dup_exempt=true 豁免按月唯一索引, 保留原创建时间) */
    protected long insertLegacyPeriod(long projectId, String month, String startOn, String endOn,
            String amount, String mode, String createdAt) {
        return jdbc.queryForObject("""
                insert into settle_customer (project_id, period, start_on, end_on, amount_total,
                    settlement_mode, source, legacy_dup_exempt, version, created_at, updated_at)
                values (?, ?, ?::date, ?::date, ?::numeric, ?, 'CURRENT', true, 1,
                    ?::timestamptz, ?::timestamptz)
                returning id
                """, Long.class, projectId, month, startOn, endOn, amount, mode, createdAt, createdAt);
    }

    /** 升级前同月多笔样本: 单行明细存量期 (ar=1, 金额=数量, coef=100) */
    protected long insertLegacyOneLine(long projectId, long comboId, String pricingKey, String month,
            String startOn, String endOn, String qty, String amount, String createdAt) {
        long id = insertLegacyPeriod(projectId, month, startOn, endOn, amount, "detail", createdAt);
        insertLegacyPeriodLine(id, comboId, pricingKey, "标注", "1", qty, amount, "100", "0",
                amount, 0);
        return id;
    }

    /** 存量结算明细行直插 (完整快照, 走历史合成口径, 供升级前同月多笔样本使用) */
    protected void insertLegacyPeriodLine(long headerId, long comboId, String pricingKey,
            String stage, String ar, String qty, String amount, String coef, String bonus,
            String finalAmount, int sortNo) {
        jdbc.update("""
                insert into settle_customer_line (customer_id, pricing_key,
                    combination_row_id, customer_stage_id, customer_stage_name, stage, data_type,
                    unit, queue, pricing_remark, ar_price, qty, amount, coef, bonus, final_amount,
                    sort_no)
                values (?, ?, ?, '9201', '标注+质检', ?, '内容审核', '条', 'Q-01', '', ?::numeric,
                    ?::numeric, ?::numeric, ?::int, ?::numeric, ?::numeric, ?)
                """, headerId, pricingKey, comboId, stage, ar, qty, amount, coef, bonus,
                finalAmount, sortNo);
    }

    protected String saveCycle(String session, String project, String type, Integer startDay,
            Integer endDay) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", project);
        body.put("type", type);
        if (startDay != null) {
            body.put("startDay", startDay);
        }
        if (endDay != null) {
            body.put("endDay", endDay);
        }
        return postAs(session, CYCLE_URL, body);
    }

    protected Map<String, Object> monthView(String session, String code, String month) {
        return rowsOf(getAs(session, "/api/settleCustomer?project=" + code + "&month=" + month));
    }

    protected static List<Map<String, Object>> periodsOf(Map<String, Object> view) {
        return (List<Map<String, Object>>) view.get("periods");
    }

    protected static List<Map<String, Object>> periodLinesOf(Map<String, Object> period) {
        return (List<Map<String, Object>>) period.get("lines");
    }

    protected static Map<String, Object> periodByStart(List<Map<String, Object>> periods,
            String startOn) {
        return periods.stream().filter(p -> startOn.equals(p.get("startOn"))).findFirst()
                .orElseThrow(() -> new AssertionError("找不到开始日期 " + startOn + " 的结算期"));
    }

    protected Integer customerVersion(Long recordId) {
        List<Integer> rows = jdbc.queryForList(
                "select version from settle_customer where id = ?", Integer.class, recordId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    protected static Long idOf(Map<String, Object> period) {
        return Long.valueOf(String.valueOf(period.get("id")));
    }

    protected Map<String, Object> monthRow(String session, String code, String month) {
        Map<String, Object> view = rowsOf(getAs(session,
                "/api/settleCustomerMonths?project=" + code));
        List<Map<String, Object>> months = (List<Map<String, Object>>) view.get("months");
        return months.stream().filter(m -> month.equals(m.get("month"))).findFirst()
                .orElseThrow(() -> new AssertionError("月份列表缺 " + month));
    }

    protected List<Map<String, Object>> timelineRows(String session, String query) {
        String body = getAs(session, "/api/bizTimeline?" + query);
        assertThat(code(body)).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows", List.class);
    }

    /** 时间线中某单据的字段变更变化项 (field → {before, after}) */
    protected static Map<String, Map<String, Object>> changesOf(Map<String, Object> row) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        List<Map<String, Object>> changes = (List<Map<String, Object>>) row.get("changes");
        for (Map<String, Object> ch : changes == null ? List.<Map<String, Object>>of() : changes) {
            Map<String, Object> pair = new LinkedHashMap<>();
            pair.put("before", ch.get("before"));
            pair.put("after", ch.get("after"));
            out.put(String.valueOf(ch.get("field")), pair);
        }
        return out;
    }

    /** 单行项目桩 + 单客户计价行 (ar=1, 金额=数量; 便于直接以数量断言金额) */
    protected long oneLineProject(long projectId, String code, String name) {
        fixtureProject(projectId, code, name);
        insertCustomerCombo(projectId, "内容审核", "条", "标注", "1", "Q-01", "");
        return projectId;
    }

    protected String lineKey() {
        return pricingKey("9201", "内容审核", "条", "Q-01", "");
    }

    protected List<Map<String, Object>> lineOf(Object qty) {
        return List.of(Map.of("pricingKey", lineKey(), "qty", qty));
    }
}
