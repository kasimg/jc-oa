package com.jc.oa;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 补卡月度上限闸 (考勤闭环测试刀 Q14, APR-1123): 上限走 AttendanceProps 默认 5 —— 同月第 6 张发起即拒
 * (已批+在途合计), 跨月各自计数, 人事管理补录端点 (punch/record) 不经过本闸。
 * 用例日期取 2026-10-12 起周一至周五, 避开休息日无班次锚的补录闸干扰。
 * V304 补卡时限刀起全局窗口默认 7 天 + 仅限当月: 本类拨钟钉 2026-10-16 让 10 月用例日期进窗口;
 * 跨月计数例 jdbc 关仅限当月开关 (finally 复位), 月限计数语义本身不变。
 */
class AttendancePatchCardLimitFlowTest extends AttendanceTestSupport {

    private record Who(long emp, String session) {
    }

    private long approverUserId;
    /** V241 起 13 型补卡有种入定义 (seed_apr01~03 或签), 定义优先于自选链 —— 审批走种子组 */
    private String seedAprSession;

    @BeforeEach
    void approver() {
        // 钉「今天」: V304 全局窗口 7 天按当天判, 10-12~16 进窗 (10-19 未来日窗口不拦过去以外)
        pin("2026-10-16 12:00:00");
        long approverEmp = employee(null);
        account(approverEmp);
        approverUserId = userIdOf(approverEmp);
        seedAprSession = loginSession("seed_apr01", "Approve2026");
    }

    private Who applicant(long groupId) {
        long emp = employee(groupId);
        return new Who(emp, account(emp));
    }

    /** 补卡单 (workDate=punchedAt 同日 18:00 下班卡; 每张日期错开避同刻幂等;
     *  刀5 起前端形状不带 punchType, 服务端就近推导 18:00 → 2 下班卡) */
    private static Map<String, Object> patchCard(String date) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 13);
        body.put("startDate", date);
        body.put("endDate", date);
        body.put("ext", "{\"workDate\":\"" + date + "\",\"stageNo\":1,\"punchedAt\":\"" + date + " 18:00:00\"}");
        return body;
    }

    private long approvedPatch(Who who, String date) {
        long id = apply(who.session(), patchCard(date), approverUserId);
        assertOk(approve(seedAprSession, id));
        return id;
    }

    /** 带补卡配置的考勤组 (空 = 跟全局/不限制; 0 语义见 G11) */
    private long groupWithPatch(Integer monthlyLimit, Integer days) {
        Map<String, Object> body = new HashMap<>(Map.of("name", uniq("ATT-GROUP"),
                "shiftId", String.valueOf(stdShift()), "attendanceType", 1,
                "workdays", MON_TO_FRI, "enabled", true));
        if (monthlyLimit != null) {
            body.put("patchCardMonthlyLimit", monthlyLimit);
        }
        if (days != null) {
            body.put("patchCardDays", days);
        }
        String resp = post("/api/attendance/group/save", body);
        assertOk(resp);
        return idIn(resp);
    }

    @Test
    @DisplayName("用量读面: 已批 + 在途同计, 组上限优先, 组未配落全局 5 (与 APR-1123 闸同源)")
    void usageReadMatchesGate() {
        Who grouped = applicant(groupWithPatch(3, null));
        approvedPatch(grouped, "2026-10-12");
        approvedPatch(grouped, "2026-10-13");
        apply(grouped.session(), patchCard("2026-10-16"), approverUserId); // 在途
        String usage = getAs(grouped.session(),
                "/api/approval/patchcard/usage?workDate=2026-10-16");
        assertOk(usage);
        assertThat(number(usage, "rows.used")).isEqualTo(3);
        assertThat(number(usage, "rows.limit")).isEqualTo(3);

        Who defaulted = applicant(fixedGroup());
        approvedPatch(defaulted, "2026-10-12");
        String global = getAs(defaulted.session(),
                "/api/approval/patchcard/usage?workDate=2026-10-12");
        assertOk(global);
        assertThat(number(global, "rows.used")).isEqualTo(1);
        assertThat(number(global, "rows.limit")).as("组未配 = 全局参数默认 5").isEqualTo(5);
    }

    @Test
    @DisplayName("用量读面 0 = 不限: limit 返回 0, 已补次数照出; workDate 缺省按当前自然月")
    void usageUnlimitedAndCurrentMonth() {
        Who a = applicant(groupWithPatch(0, null));
        approvedPatch(a, "2026-10-12");
        String usage = getAs(a.session(), "/api/approval/patchcard/usage?workDate=2026-10-12");
        assertOk(usage);
        assertThat(number(usage, "rows.used")).isEqualTo(1);
        assertThat(number(usage, "rows.limit")).isEqualTo(0);

        String noDate = getAs(a.session(), "/api/approval/patchcard/usage");
        assertOk(noDate);
        assertThat(dataValue(noDate, "rows.limit")).isEqualTo("0");
    }

    /** 不经 apply 夹具的原始发起 (拿失败报文断言码位) */
    private String rawApply(Who who, String date) {
        Map<String, Object> body = new HashMap<>(patchCard(date));
        body.put("reason", "补卡集成测试");
        body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
        return postAs(who.session(), "/api/approval/form/apply", body);
    }

    @Test
    @DisplayName("月度上限: 已批 4 张+在途 1 张后第 6 张拒 APR-1123; 第 5 张批掉后仍拒 (已批继续计数)")
    void monthlyLimitBlocksSixth() {
        Who a = applicant(fixedGroup());
        for (int d = 12; d <= 15; d++) {
            approvedPatch(a, "2026-10-" + d);
        }
        long fifth = apply(a.session(), patchCard("2026-10-16"), approverUserId);
        assertThat(code(rawApply(a, "2026-10-19"))).isEqualTo("APR-1123");
        assertOk(approve(seedAprSession, fifth));
        assertThat(code(rawApply(a, "2026-10-19"))).isEqualTo("APR-1123");
    }

    @Test
    @DisplayName("跨月各自计数: 10 月满 5 张后 11 月照发 (关仅限当月开关测计数语义, V304)")
    void crossMonthIndependent() {
        jdbc.update("update sys_config set config_value = 'false' "
                + "where config_key = 'attendance.patch_card_current_month_only'");
        try {
            Who a = applicant(fixedGroup());
            for (int d = 12; d <= 16; d++) {
                approvedPatch(a, "2026-10-" + d);
            }
            apply(a.session(), patchCard("2026-11-02"), approverUserId);
        } finally {
            jdbc.update("update sys_config set config_value = 'true' "
                    + "where config_key = 'attendance.patch_card_current_month_only'");
        }
    }

    @Test
    @DisplayName("人事补录不受限: 触限后管理端补录照常落卡")
    void hrRecordUnbounded() {
        Who a = applicant(fixedGroup());
        for (int d = 12; d <= 16; d++) {
            approvedPatch(a, "2026-10-" + d);
        }
        punch(a.emp(), 2, "2026-10-19 18:00:00");
    }
}
