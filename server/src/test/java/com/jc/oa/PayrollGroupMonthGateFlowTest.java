package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 考勤整组封账 → 计薪联动闸端到端 (V292 方案 v2 第二刀 D18–D21; 夹具口径见 PayrollEngineTestSupport):
 * 未封账计算拒 SAL-1133 且不产单 / 空批不拒 / 封账快照补建 (快照外不补) /
 * 计薪封账复核 (考勤解封拒 SAL-1134, 计算早于封账拒 SAL-1135) /
 * 工资条已发送解封须理由+勾选 (SAL-1136) 并发站内信 / 统计头 slipSent。
 */
class PayrollGroupMonthGateFlowTest extends PayrollEngineTestSupport {

    private static final String UNSEAL_MSG_TYPE = "payslip_unseal";

    @Test
    @DisplayName("D18: 考勤组当月未封账 → 计算拒 SAL-1133 并点名考勤组/年月, 不产生任何计薪单")
    void unsealedAttGroupRejectsBeforeBackfill() {
        long e = memberOn(v7GroupId, "未封账员工");
        seed(e, 21, 0, 0, "0", "0", 0);
        String groupName = jdbc.queryForObject("select name from hros_att_group where id = ?",
                String.class, attGroupId);
        String resp = post("/api/payroll/monthly/calculate", period(v7GroupId));
        assertThat(code(resp)).as(resp).isEqualTo("SAL-1133");
        assertThat(JsonPath.<String>read(resp, "$.message"))
                .contains(groupName).contains(String.valueOf(YEAR) + "年" + MONTH + "月");
        assertThat(monthlyCount(v7GroupId)).as("未封账不产单").isZero();
    }

    @Test
    @DisplayName("D19: 空批不拒 —— 封账快照为空组照常算完 (affectedCount=0), 不刷新计薪批记录")
    void emptyBatchCalculatesWithoutReject() {
        long g = group(template(List.of(baseId)));
        seedSealedMonth(g);
        String resp = post("/api/payroll/monthly/calculate", period(g));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(number(resp, "affectedCount")).isZero();
        assertThat(number(resp, "status")).isEqualTo(2);
        assertThat(monthlyCount(g)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from hros_sal_group_month where group_id = ? "
                + "and deleted = false", Integer.class, g)).as("空批不刷新批记录").isZero();
    }

    @Test
    @DisplayName("D29: 快照内缺单补建并重做; 封账后新挂成员不在快照, 不补建")
    void snapshotMembersBackfilledOnly() {
        long g = group(template(List.of(baseId)));
        long a = memberOn(g, "快照组员A");
        long b = memberOn(g, "快照组员B");
        seedSealedMonth(g);
        jdbc.update("delete from hros_sal_monthly where employee_id = ? and stat_year = ? and stat_month = ?",
                b, YEAR, MONTH);
        String resp = post("/api/payroll/monthly/calculate", period(g));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(number(resp, "affectedCount")).isEqualTo(2);
        assertThat(monthlyCount(g, b)).as("快照成员缺单补建").isEqualTo(1);
        assertThat(statusOf(b)).isEqualTo(2);
        assertThat(statusOf(a)).isEqualTo(2);

        long c = onboard(uniq(), "封账后新挂" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(g, c);
        String again = post("/api/payroll/monthly/calculate", period(g));
        assertThat(code(again)).as(again).isEqualTo("OK");
        assertThat(number(again, "affectedCount")).isEqualTo(2);
        assertThat(monthlyCount(g, c)).as("快照外成员不补建").isZero();
    }

    @Test
    @DisplayName("D29: 封账后摘出成员仍按快照进当月工资 —— 计算补建/保留并计入批")
    void detachedAfterSealStillInBatch() {
        long g = group(template(List.of(baseId)));
        long stay = memberOn(g, "留组员工");
        long detached = memberOn(g, "摘出员工");
        seedSealedMonth(g);
        assertThat(code(post("/api/payroll/monthly/calculate", period(g)))).isEqualTo("OK");
        String unbound = post("/api/attendance/member/unbind", Map.of("groupId",
                String.valueOf(attGroupOf(g)), "employeeIds", List.of(String.valueOf(detached)),
                "confirmUnsettled", true));
        assertThat(code(unbound)).as(unbound).isEqualTo("OK");
        jdbc.update("delete from hros_sal_monthly where employee_id = ? and stat_year = ? "
                + "and stat_month = ?", detached, YEAR, MONTH);
        String again = post("/api/payroll/monthly/calculate", period(g));
        assertThat(code(again)).as(again).isEqualTo("OK");
        assertThat(number(again, "affectedCount")).isEqualTo(2);
        assertThat(monthlyCount(g, detached)).as("快照内摘出成员照补建").isEqualTo(1);
        assertThat(statusOf(detached)).isEqualTo(2);
        assertThat(monthlyCount(g, stay)).isEqualTo(1);
    }

    @Test
    @DisplayName("D20: 封账复核 —— 考勤解封拒 SAL-1134; 计算早于封账拒 SAL-1135; 重算后确认通过")
    void confirmRequiresSealStillValidAndCalcNotBeforeSeal() {
        long g = group(template(List.of(baseId)));
        long e = memberOn(g, "封账复核员工");
        seedSealedMonth(g);
        assertThat(code(post("/api/payroll/monthly/calculate", period(g)))).isEqualTo("OK");

        updateSeal(g, false, "now() - interval '1 minute'");
        assertThat(code(post("/api/payroll/monthly/confirm", period(g)))).as("考勤已解封")
                .isEqualTo("SAL-1134");

        updateSeal(g, true, "now() + interval '1 hour'");
        assertThat(code(post("/api/payroll/monthly/confirm", period(g)))).as("计算早于封账")
                .isEqualTo("SAL-1135");

        updateSeal(g, true, "now() - interval '1 minute'");
        jdbc.update("update hros_sal_monthly set updated_by = null where id = ?", monthlyIdOf(e));
        String confirmed = post("/api/payroll/monthly/confirm", period(g));
        assertThat(code(confirmed)).as(confirmed).isEqualTo("OK");
        assertThat(statusOf(e)).isEqualTo(3);
        long operator = jdbc.queryForObject("select id from sys_user where username = ?",
                Long.class, SMOKE_USER);
        assertThat(jdbc.queryForObject("select updated_by from hros_sal_monthly where id = ?",
                Long.class, monthlyIdOf(e))).as("确认带操作人").isEqualTo(operator);
    }

    @Test
    @DisplayName("D21: 工资条已发送解封须理由+勾选 (SAL-1136), 通过后回待计算并发站内信; slipSent 统计")
    void sentSlipUnsealNeedsNoticeAndNotifies() {
        long g = group(template(List.of(baseId)));
        long e = memberOn(g, "解封通知员工");
        assertThat(slipSentOf(g)).as("无工资条").isFalse();

        seedSealedMonth(g);
        assertThat(code(post("/api/payroll/monthly/calculate", period(g)))).isEqualTo("OK");
        assertThat(code(post("/api/payroll/monthly/confirm", period(g)))).isEqualTo("OK");
        assertThat(statusOf(e)).isEqualTo(3);

        long userId = ensureUser("gm_gate_unseal", "解封通知测试员", "GateUnseal123");
        jdbc.update("update hros_employee set sys_user_id = ? where id = ?", userId, e);
        jdbc.update("delete from sys_message where receiver_id = ? and msg_type = ?", userId, UNSEAL_MSG_TYPE);
        seedSentSlip(g, e);
        assertThat(slipSentOf(g)).as("工资条已发送").isTrue();

        assertThat(code(post("/api/payroll/monthly/cancel-confirm", period(g)))).as("无理由不勾选")
                .isEqualTo("SAL-1136");
        assertThat(code(post("/api/payroll/monthly/cancel-confirm", cancelBody(g, "需更正", false))))
                .as("有理由未勾选").isEqualTo("SAL-1136");
        assertThat(code(post("/api/payroll/monthly/cancel-confirm", cancelBody(g, "", true))))
                .as("勾选无理由").isEqualTo("SAL-1136");

        String ok = post("/api/payroll/monthly/cancel-confirm", cancelBody(g, "金额需更正", true));
        assertThat(code(ok)).as(ok).isEqualTo("OK");
        assertThat(statusOf(e)).as("解封回待计算").isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from sys_message where receiver_id = ? "
                + "and msg_type = ?", Long.class, userId, UNSEAL_MSG_TYPE)).as("站内信已发").isEqualTo(1);
    }

    // ==== 夹具 ====

    /** 建档挂组 (固定 2024-01-05 入职), 返回员工 id */
    private long memberOn(long configId, String name) {
        long id = onboard(uniq(), name + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(configId, id);
        return id;
    }

    /** 解封请求 (reason/notifyAck 按需带) */
    private static Map<String, Object> cancelBody(long configId, String reason, boolean notifyAck) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("groupId", String.valueOf(configId));
        body.put("year", YEAR);
        body.put("month", MONTH);
        body.put("reason", reason);
        body.put("notifyAck", notifyAck);
        return body;
    }

    /** 封账态覆盖 (sealedAt 传 SQL 表达式: now() ± interval) */
    private void updateSeal(long configId, boolean sealed, String sealedAtExpression) {
        jdbc.update("update hros_att_group_month set sealed = ?, sealed_at = " + sealedAtExpression
                + " where group_id = ? and stat_year = ? and stat_month = ? and deleted = false",
                sealed, attGroupOf(configId), YEAR, MONTH);
    }

    /** 已发送工资条批 + 批行直落 (本组该月, 状态 2 已发送) */
    private void seedSentSlip(long configId, long employeeId) {
        Long templateId = jdbc.queryForObject("select template_id from hros_sal_group where id = ?",
                Long.class, configId);
        Long batchId = jdbc.queryForObject("""
                insert into hros_sal_slip_batch (name, stat_year, stat_month, status, slip_count, sent_at)
                values (?, ?, ?, 2, 1, now()) returning id
                """, Long.class, "S-" + uniq(), YEAR, MONTH);
        jdbc.update("""
                insert into hros_sal_slip_row (batch_id, employee_id, group_id, template_id, confirm_status)
                values (?, ?, ?, ?, 0)
                """, batchId, employeeId, configId, templateId);
    }

    /** 统计头 slipSent (当月该组已有发给本组员工的工资条) */
    private boolean slipSentOf(long configId) {
        String resp = get("/api/payroll/monthly-statistics?groupId=" + configId
                + "&year=" + YEAR + "&month=" + MONTH);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return JsonPath.<Boolean>read(resp, "$.data.rows.slipSent");
    }

    private int monthlyCount(long configId) {
        return jdbc.queryForObject("select count(*) from hros_sal_monthly where group_id = ? "
                + "and deleted = false", Integer.class, configId);
    }

    private int monthlyCount(long configId, long employeeId) {
        return jdbc.queryForObject("""
                select count(*) from hros_sal_monthly
                where group_id = ? and employee_id = ? and stat_year = ? and stat_month = ?
                  and deleted = false
                """, Integer.class, configId, employeeId, YEAR, MONTH);
    }
}