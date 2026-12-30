package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 刀5 补卡表单改版验收: ext 收 workDate/stageNo/punchedAt (前端手选时刻原样落库),
 * punchType 服务端按「手选时刻与班段上/下班时刻就近匹配」推导落值 (不再信前端, 塞了也覆写);
 * 三闸 (无排班 APR-1128 / 可补天数窗口 APR-1131 / 月度上限 APR-1123) 行为不变。
 * 标准班 09:00–18:00 (午休 12:00–13:30), 用例日期取 2026-11-10 起周二至周四。
 */
class ApprovalPatchCardReworkFlowTest extends AttendanceTestSupport {

    private long approverUserId;
    /** V241 起 13 型补卡有种入定义 (seed_apr01~03 或签), 定义优先于自选链 —— 审批走种子组 */
    private String seedAprSession;

    @BeforeEach
    void approver() {
        // 钉「今天」: 窗口闸 (patchCardDays) 与月上限计数按当天判, 免真时钟漂移
        pin("2026-11-15 12:00:00");
        long approverEmp = employee(null);
        account(approverEmp);
        approverUserId = userIdOf(approverEmp);
        seedAprSession = loginSession("seed_apr01", "Approve2026");
    }

    private record Who(long emp, String session) {
    }

    private Who applicant(Long groupId) {
        long emp = employee(groupId);
        return new Who(emp, account(emp));
    }

    /** 补卡申请体 (ext = 前端新形状 workDate/stageNo/punchedAt, 不带 punchType; rawExt 非空整体覆盖) */
    private static Map<String, Object> patchCard(String date, String hhmm, String rawExt) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 13);
        body.put("startDate", date);
        body.put("endDate", date);
        body.put("ext", rawExt != null ? rawExt
                : "{\"workDate\":\"" + date + "\",\"stageNo\":1,\"punchedAt\":\"" + date + " " + hhmm + ":00\"}");
        return body;
    }

    /** 不经 apply 夹具的原始发起 (拿失败报文断言码位) */
    private String rawApply(Who who, String date, String hhmm, String rawExt) {
        Map<String, Object> body = new HashMap<>(patchCard(date, hhmm, rawExt));
        body.put("reason", "补卡改版集成测试");
        body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
        return postAs(who.session(), "/api/approval/form/apply", body);
    }

    /** 落库 ext 解析 (推导值随单落库, 回写 handler 与详情同吃这份 ext) */
    private Map<String, Object> extMapOf(long formId) {
        String raw = jdbc.queryForObject("select ext from hros_approval_form where id = ?", String.class, formId);
        return JsonPath.parse(raw).read("$", Map.class);
    }

    /** 发起响应取单据 id (data.form.id 形, 照 apply 夹具) */
    private static long formIdOf(String resp) {
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    /** 带补卡规则的组 (patchCardDays / patchCardMonthlyLimit; 值 null = 不带该键) */
    private long groupWithRules(Integer patchCardDays, Integer monthlyLimit) {
        Map<String, Object> body = new HashMap<>(Map.of("name", uniq("ATT-GROUP"),
                "shiftId", String.valueOf(stdShift()), "attendanceType", 1,
                "workdays", MON_TO_FRI, "enabled", true));
        if (patchCardDays != null) {
            body.put("patchCardDays", patchCardDays);
        }
        if (monthlyLimit != null) {
            body.put("patchCardMonthlyLimit", monthlyLimit);
        }
        return idIn(post("/api/attendance/group/save", body));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "手选时刻=班段上班时刻 (前端默认带出), 09:00, 1",
        "手选时刻靠上班卡, 08:55, 1",
        "手选时刻靠下班卡, 18:05, 2",
        "等距归上班卡, 13:30, 1",
    })
    @DisplayName("punchType 就近推导 + punchedAt 手选值原样落库")
    void nearestDerivesPunchType(String label, String hhmm, int expected) {
        Who a = applicant(fixedGroup());
        String resp = rawApply(a, "2026-11-10", hhmm, null);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        Map<String, Object> ext = extMapOf(formIdOf(resp));
        assertThat(ext.get("punchType")).isEqualTo(expected);
        assertThat(ext.get("punchedAt")).isEqualTo("2026-11-10 " + hhmm + ":00");
    }

    @Test
    @DisplayName("前端塞的 punchType 一律被推导值覆写 (不再信前端)")
    void frontPunchTypeOverwritten() {
        Who a = applicant(fixedGroup());
        String resp = rawApply(a, "2026-11-10", "08:55",
                "{\"workDate\":\"2026-11-10\",\"stageNo\":1,\"punchType\":2,"
                        + "\"punchedAt\":\"2026-11-10 08:55:00\"}");
        assertThat(code(resp)).isEqualTo("OK");
        assertThat(extMapOf(formIdOf(resp)).get("punchType")).isEqualTo(1);
    }

    @Test
    @DisplayName("当日无排班 (周六) 拒 APR-1128; punchedAt 缺失/非法折 APR-1082")
    void noShiftAndMissingPunchedAt() {
        Who a = applicant(fixedGroup());
        assertThat(code(rawApply(a, "2026-11-14", "09:00", null))).isEqualTo("APR-1128");
        assertThat(code(rawApply(a, "2026-11-10", null,
                "{\"workDate\":\"2026-11-10\",\"stageNo\":1}"))).isEqualTo("APR-1082");
        assertThat(code(rawApply(a, "2026-11-10", null,
                "{\"workDate\":\"2026-11-10\",\"punchedAt\":\"08:55\"}"))).isEqualTo("APR-1082");
    }

    @Test
    @DisplayName("可补天数窗口照旧: 组 patchCardDays=7, 早于窗口拒 APR-1131, 窗口内过")
    void daysWindowUnchanged() {
        Who a = applicant(groupWithRules(7, null));
        assertThat(code(rawApply(a, "2026-11-02", "09:00", null))).isEqualTo("APR-1131");
        assertThat(code(rawApply(a, "2026-11-10", "09:00", null))).isEqualTo("OK");
    }

    @Test
    @DisplayName("月度上限照旧: 组上限 1, 已批 1 张后第 2 张拒 APR-1123")
    void monthlyLimitUnchanged() {
        Who a = applicant(groupWithRules(null, 1));
        long first = formIdOf(rawApply(a, "2026-11-10", "09:00", null));
        assertOk(approve(seedAprSession, first));
        assertThat(code(rawApply(a, "2026-11-11", "09:00", null))).isEqualTo("APR-1123");
    }
}
