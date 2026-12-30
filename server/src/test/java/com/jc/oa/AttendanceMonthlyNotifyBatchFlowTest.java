package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 考勤月报下发确认/提醒「按人发」端到端验收 (任务计划-薪酬批量能力-2026-11-13 §五 切片 3):
 * ① 同月两批不同人各发一次都发出 (幂等键含名单指纹, 第二批不被第一批的短窗吞);
 * ② 同名单 (乱序) 重复发 = 同一批, 第二次返回 0 (短窗幂等仍生效);
 * ③ 不传 employeeIds = 整月全量 (人数 = 该月月行 ∩ 有账号桥接的员工数);
 * ④ 提醒未确认 + 指定人 = 只发勾中且 confirm_status=0 的人。
 * 各例用不同月份 (2026-03/04/05/12) 且避开其它考勤用例 (1/2/6/7/8/9/10 月),
 * 防同类跨例幂等键 (进程内 Map) 互相影响。
 */
class AttendanceMonthlyNotifyBatchFlowTest extends AttendanceTestSupport {

    /** 建员工 + 指定日打卡重算 + 该月月报行 + 账号桥接, 返回员工 id */
    private long withMonthly(String date, int year, int month) {
        long emp = employee(fixedGroup());
        day(emp, date, "09:00", "18:00");
        assertOk(recalc(emp, date, date));
        assertOk(recalcMonth(emp, year, month));
        account(emp);
        return emp;
    }

    /** POST notify (employeeIds 传 null = 不传该键) */
    private String notify(String year, String month, int action, List<Long> employeeIds) {
        Map<String, Object> body = new HashMap<>(Map.of("year", year, "month", month, "action", action));
        if (employeeIds != null) {
            body.put("employeeIds", employeeIds);
        }
        return post("/api/attendance/monthly/notify", body);
    }

    /** notify 的 data 是标量投递人数 (非对象) */
    private static int sentOf(String resp) {
        assertOk(resp);
        return JsonPath.parse(resp).read("$.data", Integer.class);
    }

    @Test
    @DisplayName("NB01 按人下发: 同月先发 A 再发 B 都发出 (键含名单), 同月同 3 人乱序重复发返回 0")
    void twoBatchesBothDelivered() {
        long a = withMonthly("2026-05-05", 2026, 5);
        long b = withMonthly("2026-05-05", 2026, 5);
        long c = withMonthly("2026-05-05", 2026, 5);
        // 两批不同人: 第二批不被第一批的短窗吞 (幂等键含名单)
        assertThat(sentOf(notify("2026", "5", 1, List.of(a)))).isEqualTo(1);
        assertThat(sentOf(notify("2026", "5", 1, List.of(b)))).isEqualTo(1);
        assertThat(sentOf(notify("2026", "5", 1, List.of(a, b, c)))).isEqualTo(3);
        // 乱序同名单 = 指纹相同 = 同一批, 短窗内第二次返回 0
        assertThat(sentOf(notify("2026", "5", 1, List.of(c, b, a)))).isZero();
    }

    @Test
    @DisplayName("NB02 不传名单 = 整月全量: 返回人数 = 该月月行有账号桥接的员工数")
    void fullMonthWithoutIds() {
        withMonthly("2026-04-01", 2026, 4);
        withMonthly("2026-04-01", 2026, 4);
        int expected = jdbc.queryForObject("""
                select count(distinct e.sys_user_id) from hros_att_monthly m
                join hros_employee e on e.id = m.employee_id and e.deleted = false
                where m.stat_year = 2026 and m.stat_month = 4 and m.deleted = false
                  and e.sys_user_id is not null
                """, Integer.class);
        assertThat(expected).isGreaterThanOrEqualTo(2);
        assertThat(sentOf(notify("2026", "4", 1, null))).isEqualTo(expected);
    }

    @Test
    @DisplayName("NB03 提醒未确认 + 指定人: 只发勾中且 confirm_status=0 的人 (已确认的静默跳过)")
    void remindOnlyUnconfirmedScoped() {
        long pending = withMonthly("2026-03-02", 2026, 3);
        long done = withMonthly("2026-03-02", 2026, 3);
        assertOk(post("/api/attendance/monthly/confirm", ymOf(done, 2026, 3)));
        assertThat(sentOf(notify("2026", "3", 2, List.of(pending, done)))).isEqualTo(1);
        // 只勾已确认的人 = 收件集空, 静默 0
        assertThat(sentOf(notify("2026", "3", 2, List.of(done)))).isZero();
    }

    @Test
    @DisplayName("NB04 按组收窄 (V292): 传 groupId 只发该考勤组当月月行; 未传维持全月")
    void groupScopeNarrowsReceivers() {
        long groupA = fixedGroup();
        inGroup(groupA);
        long groupB = fixedGroup();
        inGroup(groupB);
        assertThat(sentOf(notifyGroup("2024", "12", 1, groupA))).isEqualTo(1);
        assertThat(sentOf(notifyGroup("2024", "12", 1, groupB))).isEqualTo(1);
        // 同月整月全量 = A+B 两人 (与组收窄是不同幂等键, 不被前面的组发吞)
        // 年月用 2024-12: 避开其它测试按 YearMonth.now() 往当月造月报行 (2026-12-17 曾撞当月全量=3)
        assertThat(sentOf(notify("2024", "12", 1, null))).isEqualTo(2);
    }

    /** 指定组内建员工 + 打卡重算出当月月报行 + 账号桥接 */
    private void inGroup(long groupId) {
        long emp = employee(groupId);
        day(emp, "2024-12-01", "09:00", "18:00");
        assertOk(recalc(emp, "2024-12-01", "2024-12-01"));
        assertOk(recalcMonth(emp, 2024, 12));
        account(emp);
    }

    /** POST notify 带 groupId (只发该考勤组当月月行) */
    private String notifyGroup(String year, String month, int action, long groupId) {
        return post("/api/attendance/monthly/notify", Map.of("year", year, "month", month,
                "action", action, "groupId", String.valueOf(groupId)));
    }
}
