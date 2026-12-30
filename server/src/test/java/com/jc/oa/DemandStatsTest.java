package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 需求统计 (切片5, GET /api/demand/stats): 任务计划 §3.2 五组公式表驱动钉子 +
 * 我的统计 (受理人视角) / admin 全员与按受理人筛选 / 非管理点 1011 / 月份边界 / 空分母。
 *
 * <p>造数走 {@link DemandStatsFixture} 显式时间戳 (「我的统计」= handler 域绩效视角):
 * 新增/分类分布按 submitted_at, 完成/生命周期/按时率/加权分/评价按 closed_at,
 * 平均处理时长按 finished_at。</p>
 */
class DemandStatsTest extends DemandTestSupport {

    private static final String MONTH = "2026-03";

    @Test
    @DisplayName("五组公式: 新增 5 / 完成 3 / 处理 123.5 小时 / 生命周期 9.7 天 / 按时 50% / 加权 6 / 四维 3.5·3.5·2.5·3.5 综合 3.3 / 分类分布")
    void formulasPinned() {
        seedMarchRows();
        String json = stats(handlerCookie, MONTH, null);

        assertThat(code(json)).isEqualTo("OK");
        assertThat(num(json, "newCount")).isEqualTo(5);   // S1 S3 S4 S6 S7 (S2 提交在上月, S5 他人受理)
        assertThat(num(json, "doneCount")).isEqualTo(3);  // S1 S2 S7 (S4 关闭在下月, S5 他人)
        assertThat(strValue(json, "avgHandleText")).isEqualTo("123.5 小时"); // (72+24+374+24)/4 小时
        assertThat(strValue(json, "avgLifecycleText")).isEqualTo("9.7 天");  // (120+503+72)/3 小时
        assertThat(strValue(json, "onTimeText")).isEqualTo("50%");           // S1 按时 / S2 逾期, S7 空期望不计
        assertThat(num(json, "onTimeCount")).isEqualTo(1);
        assertThat(num(json, "onTimeBase")).isEqualTo(2);
        assertThat(num(json, "workloadScore")).isEqualTo(6);             // 重3 + 轻1 + 中2
        assertThat(dec(json, "ratingSpeed")).isEqualTo(3.5);
        assertThat(dec(json, "ratingProfessional")).isEqualTo(3.5);
        assertThat(dec(json, "ratingCommunication")).isEqualTo(2.5);
        assertThat(dec(json, "ratingOverall")).isEqualTo(3.5);
        assertThat(dec(json, "ratingAvg")).isEqualTo(3.3); // (5+4+3+4+2+3+2+3)/8 = 3.25 → 3.3 (只计 S1/S2, S7 未评价)
        assertThat(catText(json)).isEqualTo("默认:2,咨询:1,故障修复:1,数据导出:1");
    }

    @Test
    @DisplayName("范围: admin 全员 / 按受理人筛选; 非管理点指名他人拒 DEMAND-1011; 本人空分母出 —/null/0")
    void scopeAndPermissions() {
        seedMarchRows();

        String all = stats(mgrCookie, MONTH, null);
        assertThat(num(all, "newCount")).isEqualTo(6);    // + S5
        assertThat(num(all, "doneCount")).isEqualTo(4);   // + S5
        assertThat(strValue(all, "avgHandleText")).isEqualTo("103.6 小时");
        assertThat(strValue(all, "avgLifecycleText")).isEqualTo("8.0 天");
        assertThat(strValue(all, "onTimeText")).isEqualTo("33%"); // S1 按时 / S2 S5 逾期
        assertThat(num(all, "workloadScore")).isEqualTo(8);
        assertThat(dec(all, "ratingSpeed")).isEqualTo(2.7);
        assertThat(dec(all, "ratingCommunication")).isEqualTo(2.0);
        assertThat(dec(all, "ratingAvg")).isEqualTo(2.5); // (26+4)/12
        assertThat(catText(all)).isEqualTo("默认:3,咨询:1,故障修复:1,数据导出:1");

        String filtered = stats(mgrCookie, MONTH, outId);
        assertThat(num(filtered, "newCount")).isEqualTo(1);
        assertThat(num(filtered, "doneCount")).isEqualTo(1);
        assertThat(strValue(filtered, "avgHandleText")).isEqualTo("24.0 小时");
        assertThat(strValue(filtered, "avgLifecycleText")).isEqualTo("3.0 天");
        assertThat(strValue(filtered, "onTimeText")).isEqualTo("0%");
        assertThat(num(filtered, "workloadScore")).isEqualTo(2);
        assertThat(dec(filtered, "ratingAvg")).isEqualTo(1.0);
        assertThat(catText(filtered)).isEqualTo("默认:1");

        assertThat(code(stats(handlerCookie, MONTH, outId))).isEqualTo("DEMAND-1011");
        assertThat(code(stats(subCookie, MONTH, handlerId))).isEqualTo("DEMAND-1011");

        String mine = stats(subCookie, MONTH, null); // 缺省 = 我的统计 (该员工作为受理人 = 零单)
        assertThat(code(mine)).isEqualTo("OK");
        assertThat(num(mine, "newCount")).isZero();
        assertThat(num(mine, "doneCount")).isZero();
        assertThat(strValue(mine, "avgHandleText")).isEqualTo("—");
        assertThat(strValue(mine, "avgLifecycleText")).isEqualTo("—");
        assertThat(strValue(mine, "onTimeText")).isEqualTo("—");
        assertThat(num(mine, "workloadScore")).isZero();
        assertThat(value(mine, "ratingAvg")).isNull();
        assertThat(catText(mine)).isEmpty();
    }

    @Test
    @DisplayName("月份边界: closed_at 恰落月初计入当月/恰落次月不计, submitted_at 月末月末计入、次月零点归次月")
    void monthBoundariesPinned() {
        seed("B1", "默认", 3,
                at("2026-02-01 09:00", "2026-02-02 09:00", "2026-02-03 09:00", "2026-03-01 00:00"),
                1, "2026-03-05", new int[]{3, 3, 3, 3});
        seed("B2", "故障修复", 3,
                at("2026-03-15 09:00", "2026-03-16 09:00", "2026-03-31 23:00", "2026-04-01 00:00"),
                2, "2026-03-31", new int[]{4, 4, 4, 4});
        seed("B3", "默认", 0, at("2026-03-31 23:59", null, null, null), null, null, null);
        seed("B4", "默认", 0, at("2026-04-01 00:00", null, null, null), null, null, null);

        String march = stats(handlerCookie, MONTH, null);
        assertThat(num(march, "newCount")).isEqualTo(2);   // B2 月内 + B3 月末 23:59
        assertThat(num(march, "doneCount")).isEqualTo(1);  // B1 恰落 03-01 00:00; B2 关闭在次月
        assertThat(strValue(march, "avgHandleText")).isEqualTo("374.0 小时"); // 仅 B2 finished 在月内
        assertThat(strValue(march, "avgLifecycleText")).isEqualTo("27.6 天");  // 仅 B1
        assertThat(strValue(march, "onTimeText")).isEqualTo("100%");
        assertThat(num(march, "workloadScore")).isEqualTo(1);
        assertThat(dec(march, "ratingAvg")).isEqualTo(3.0);
        assertThat(catText(march)).isEqualTo("故障修复:1,默认:1");

        String april = stats(handlerCookie, "2026-04", null);
        assertThat(num(april, "newCount")).isEqualTo(1);   // B4 恰落 04-01 00:00
        assertThat(num(april, "doneCount")).isEqualTo(1);  // B2 关闭在次月
        assertThat(strValue(april, "avgHandleText")).isEqualTo("—");
        assertThat(strValue(april, "avgLifecycleText")).isEqualTo("16.6 天");
        assertThat(strValue(april, "onTimeText")).isEqualTo("0%"); // 04-01 完成 > 03-31 期望
        assertThat(num(april, "workloadScore")).isEqualTo(2);
        assertThat(dec(april, "ratingAvg")).isEqualTo(4.0);
        assertThat(catText(april)).isEqualTo("默认:1");
    }

    @Test
    @DisplayName("月份缺省 = 当月; 非法月份 COMMON-0001 (静默回落会让人以为筛过了)")
    void monthDefaultsAndValidation() {
        jdbc.update("""
                insert into demand_main (code, title, description, category, priority,
                    submitter_user_id, submitter_name, handler_user_id, handler_name, status,
                    submitted_at, accepted_at, finished_at, verified_at, closed_at, workload,
                    rating_speed, rating_professional, rating_communication, rating_overall,
                    rating_avg, proxy, attachments)
                values ('N1', 'N1', '', '默认', 2, ?, ?, ?, ?, 3,
                    now(), now(), now(), now(), now(), 2, 5, 5, 5, 5, 5.0, false, '[]')
                """, subId, SUB_NAME, handlerId, HAND_NAME);

        String json = stats(handlerCookie, null, null);
        assertThat(num(json, "newCount")).isEqualTo(1);
        assertThat(num(json, "doneCount")).isEqualTo(1);
        assertThat(dec(json, "ratingAvg")).isEqualTo(5.0);
        assertThat(code(stats(mgrCookie, "2026-13", null))).isEqualTo("COMMON-0001");
    }

    /** 五组公式共用造数 (全部提交人 = subId; 除 S5 外全部受理人 = handlerId) */
    private void seedMarchRows() {
        seed("S1", "默认", 3,
                at("2026-03-01 09:00", "2026-03-02 09:00", "2026-03-05 09:00", "2026-03-06 09:00"),
                3, "2026-03-10", new int[]{5, 4, 3, 4});
        seed("S2", "故障修复", 3,
                at("2026-02-27 10:00", "2026-03-01 09:00", "2026-03-02 09:00", "2026-03-20 09:00"),
                1, "2026-03-15", new int[]{2, 3, 2, 3});
        seed("S3", "故障修复", 0, at("2026-03-31 23:59", null, null, null), null, null, null);
        seed("S4", "数据导出", 3,
                at("2026-03-15 09:00", "2026-03-16 09:00", "2026-03-31 23:00", "2026-04-01 00:00"),
                2, "2026-04-05", new int[]{4, 4, 4, 4});
        seed("S6", "咨询", 4, at("2026-03-08 10:00", null, null, null), null, null, null);
        seed("S7", "默认", 3,
                at("2026-03-20 09:00", "2026-03-21 09:00", "2026-03-22 09:00", "2026-03-23 09:00"),
                2, null, null);
        DemandStatsFixture.seed(jdbc, "S5", "默认", subId, SUB_NAME, outId, OUT_NAME, 3,
                at("2026-03-10 09:00", "2026-03-11 09:00", "2026-03-12 09:00", "2026-03-13 09:00"),
                2, "2026-03-12", new int[]{1, 1, 1, 1}, false);
    }

    private void seed(String code, String category, int status, String[] at, Integer workload,
            String due, int[] ratings) {
        DemandStatsFixture.seed(jdbc, code, category, subId, SUB_NAME, handlerId, HAND_NAME,
                status, at, workload, due, ratings, false);
    }

    private static String[] at(String submitted, String accepted, String finished, String closed) {
        return new String[]{submitted, accepted, finished, closed};
    }

    private String stats(String session, String month, Long handlerId) {
        UriComponentsBuilder b = UriComponentsBuilder.fromPath("/api/demand/stats");
        if (month != null) {
            b.queryParam("month", month);
        }
        if (handlerId != null) {
            b.queryParam("handlerId", handlerId);
        }
        ResponseEntity<String> resp = rest.exchange(b.encode().build().toUri(), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private static Object value(String json, String key) {
        return JsonPath.parse(json).read("$.data.rows." + key);
    }

    /** long 全局序列化成字符串 (JacksonConfig), 数字/字符串两形都收 */
    private static long num(String json, String key) {
        Object v = value(json, key);
        return v instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(v));
    }

    /** BigDecimal 同样序列化成字符串 (1 位小数) */
    private static double dec(String json, String key) {
        Object v = value(json, key);
        return v instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(v));
    }

    private static String strValue(String json, String key) {
        return (String) value(json, key);
    }

    @SuppressWarnings("unchecked")
    private static String catText(String json) {
        List<Map<String, Object>> cats = JsonPath.parse(json).read("$.data.rows.categories", List.class);
        return cats.stream().map(c -> c.get("category") + ":" + c.get("count"))
                .collect(Collectors.joining(","));
    }
}