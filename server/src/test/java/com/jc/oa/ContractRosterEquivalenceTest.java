package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 未签/待解除列表等价性钉 (跨域 SQL 从严拆分前后同数字同顺序同拼列):
 * keyword 命中、分页 total/翻页/越界页、排序 (入职倒序)、部门/岗位名拼列、
 * 无覆盖期合同的员工仍在未签且末次结束日取最晚、无有效合同/仅已解除合同的员工不进待解除。
 */
class ContractRosterEquivalenceTest extends ContractFlowTestSupport {

    private static List<String> empNos(List<Map<String, Object>> rows) {
        return rows.stream().map(r -> String.valueOf(r.get("empNo"))).toList();
    }

    private static long total(String json) {
        Object value = JsonPath.parse(json).read("$.data.rows.total", Object.class);
        assertThat(value).isNotNull();
        return Long.parseLong(String.valueOf(value));
    }

    private String textOf(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    @Test
    void notSignedPagingOrderingColumnsAndLastEnd() {
        onboard("FLOW-CTR-Q1", "未签甲", 0, OaTime.today().minusDays(90));
        onboard("FLOW-CTR-Q2", "未签乙", 0, OaTime.today().minusDays(60));
        long q3 = onboard("FLOW-CTR-Q3", "未签丙", 0, OaTime.today().minusDays(30));
        // 两份已过期合同 (不覆盖今天): 员工仍在未签列表, 末次合同结束日取两份最晚
        signId(q3, typeId(1), "FLOW-CTR-701",
                OaTime.today().minusDays(100), OaTime.today().minusDays(50));
        signId(q3, typeId(1), "FLOW-CTR-702",
                OaTime.today().minusDays(100), OaTime.today().minusDays(10));

        String page1 = get("/api/personnel/contract/not-signed?keyword=FLOW-CTR-Q&page=1&size=2");
        assertThat(total(page1)).isEqualTo(3);
        List<Map<String, Object>> rows1 = rows(page1);
        assertThat(empNos(rows1)).containsExactly("FLOW-CTR-Q3", "FLOW-CTR-Q2");
        assertThat(String.valueOf(rows1.get(0).get("departmentName")))
                .isEqualTo(textOf("select name from hros_department where id = ?", deptTech));
        assertThat(String.valueOf(rows1.get(0).get("positionName")))
                .isEqualTo(textOf("select name from hros_position where id = ?", posDev));
        assertThat(String.valueOf(rows1.get(0).get("workStatusText"))).isEqualTo("正式");
        assertThat(String.valueOf(rows1.get(0).get("lastContractEndDate")))
                .isEqualTo(OaTime.DATE.format(OaTime.today().minusDays(10)));
        assertThat(String.valueOf(rows1.get(1).get("lastContractEndDate"))).isEmpty();

        assertThat(empNos(rows(get(
                "/api/personnel/contract/not-signed?keyword=FLOW-CTR-Q&page=2&size=2"))))
                .containsExactly("FLOW-CTR-Q1");
        String page3 = get("/api/personnel/contract/not-signed?keyword=FLOW-CTR-Q&page=3&size=2");
        assertThat(total(page3)).isEqualTo(3);
        assertThat(rows(page3)).isEmpty();
        assertThat(total(get("/api/personnel/contract/not-signed?keyword=FLOW-CTR-Q2")))
                .isEqualTo(1);
    }

    @Test
    void needTerminateAggregatesAndExclusions() {
        long t1 = onboard("FLOW-CTR-T1", "待解甲", 0, OaTime.today().minusDays(40));
        long t2 = onboard("FLOW-CTR-T2", "待解乙", 0, OaTime.today().minusDays(40));
        long t3 = onboard("FLOW-CTR-T3", "待解丙", 0, OaTime.today().minusDays(40));
        signId(t1, typeId(1), "FLOW-CTR-801",
                OaTime.today().minusDays(10), OaTime.today().plusDays(30));
        signId(t1, typeId(1), "FLOW-CTR-802",
                OaTime.today().minusDays(10), OaTime.today().plusDays(200));
        long t2Contract = signId(t2, typeId(1), "FLOW-CTR-803",
                OaTime.today().minusDays(10), OaTime.today().plusDays(100));
        assertThat(code(post("/api/personnel/contract/remove", Map.of(
                "id", String.valueOf(t2Contract),
                "date", OaTime.DATE.format(OaTime.today()))))).isEqualTo("OK");
        applyLeave(t1);
        applyLeave(t2);
        applyLeave(t3);

        List<Map<String, Object>> all = rows(
                get("/api/personnel/contract/need-terminate?page=1&size=200"));
        assertThat(empNos(all)).contains("FLOW-CTR-T1")
                .doesNotContain("FLOW-CTR-T2", "FLOW-CTR-T3");
        Map<String, Object> row = all.stream()
                .filter(r -> "FLOW-CTR-T1".equals(String.valueOf(r.get("empNo"))))
                .findFirst().orElseThrow();
        assertThat(String.valueOf(row.get("contractCount"))).isEqualTo("2");
        assertThat(String.valueOf(row.get("minContractEndDate")))
                .isEqualTo(OaTime.DATE.format(OaTime.today().plusDays(30)));
        assertThat(String.valueOf(row.get("maxContractEndDate")))
                .isEqualTo(OaTime.DATE.format(OaTime.today().plusDays(200)));
    }

    private void applyLeave(long employeeId) {
        assertThat(code(post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(employeeId), "leaveType", 4, "leaveReason", 19,
                "leaveDate", OaTime.DATE.format(OaTime.today().plusDays(5)))))).isEqualTo("OK");
    }
}
