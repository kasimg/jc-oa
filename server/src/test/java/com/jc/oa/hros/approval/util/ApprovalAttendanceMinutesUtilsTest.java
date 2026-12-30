package com.jc.oa.hros.approval.util;

import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 时间三段式分钟数单源 (计划档 §3.1 T1/T2/T3/T4/T6/T7 纯函数面): 公出/出差完整直差可跨天跨夜,
 * 加班同日直差; 无时刻/非法/倒挂 = null 不写键 (D38 过渡期); attach 只碰 ext.durationMinutes,
 * duration_hours 列不在本件射程 (D39)。
 */
class ApprovalAttendanceMinutesUtilsTest {

    private static ApprovalFormEntity form(int formType, String startDate, String endDate,
            String ext) {
        ApprovalFormEntity f = new ApprovalFormEntity();
        f.setFormType(formType);
        f.setStartDate(startDate == null ? null : LocalDate.parse(startDate));
        f.setEndDate(endDate == null ? null : LocalDate.parse(endDate));
        f.setExt(ext);
        return f;
    }

    @Test
    @DisplayName("公出: 14:00~17:00 = 180 (T1), 14:00~14:25 = 25 (T2), 跨夜 22:00→次日 02:00 = 240")
    void outingMinutes() {
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(10, "2026-11-25", null,
                "{\"startTime\":\"14:00\",\"endTime\":\"17:00\"}"))).isEqualTo(180);
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(10, "2026-11-25", null,
                "{\"startTime\":\"14:00\",\"endTime\":\"14:25\"}"))).isEqualTo(25);
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(10, "2026-11-20", "2026-11-21",
                "{\"startTime\":\"22:00\",\"endTime\":\"02:00\"}"))).isEqualTo(240);
    }

    @Test
    @DisplayName("出差: 09:00 → 次日 12:00 = 1620 (跨天直差)")
    void tripMinutes() {
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(11, "2026-11-20", "2026-11-21",
                "{\"startTime\":\"09:00\",\"endTime\":\"12:00\"}"))).isEqualTo(1620);
    }

    @Test
    @DisplayName("加班: 同日起止直差; 起止日期不同 = null (后端 APR-1108 拒, T3 服务端同口径)")
    void overtimeMinutes() {
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(12, "2026-08-04", "2026-08-04",
                "{\"startTime\":\"18:00\",\"endTime\":\"21:00\"}"))).isEqualTo(180);
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(12, "2026-08-04", "2026-08-05",
                "{\"startTime\":\"22:00\",\"endTime\":\"02:00\"}"))).isNull();
    }

    @Test
    @DisplayName("无时刻/单边/非法/倒挂/非三型 = null (T4/T6; D38 不拦必填)")
    void missingOrInvalidTimesYieldNull() {
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(10, "2026-11-25", null, null)))
                .isNull();
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(10, "2026-11-25", null,
                "{\"startTime\":\"14:00\"}"))).isNull();
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(10, "2026-11-25", null,
                "{\"startTime\":\"9点\",\"endTime\":\"17:00\"}"))).isNull();
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(10, "2026-11-25", null,
                "{\"startTime\":\"17:00\",\"endTime\":\"09:00\"}"))).isNull();
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(9, "2026-11-25", null,
                "{\"startTime\":\"09:00\",\"endTime\":\"17:00\"}"))).isNull();
        assertThat(ApprovalAttendanceMinutesUtils.minutesOf(form(13, "2026-11-25", null,
                "{\"workDate\":\"2026-11-25\",\"punchedAt\":\"2026-11-25 09:00:00\"}"))).isNull();
    }

    @Test
    @DisplayName("attach: 有分钟写 ext.durationMinutes, 原有 ext 键保留; 无时刻不写键; 客户端伪造键被清除")
    void attachWritesServerMinutesOnly() {
        ApprovalFormEntity timed = form(10, "2026-11-25", null,
                "{\"startTime\":\"14:00\",\"endTime\":\"17:00\",\"place\":\"杭州\"}");
        ApprovalAttendanceMinutesUtils.attach(timed);
        assertThat(timed.getExt()).contains("\"durationMinutes\":180").contains("\"place\":\"杭州\"")
                .contains("\"startTime\":\"14:00\"");

        ApprovalFormEntity untimed = form(10, "2026-11-25", null, "{\"place\":\"杭州\"}");
        ApprovalAttendanceMinutesUtils.attach(untimed);
        assertThat(untimed.getExt()).isEqualTo("{\"place\":\"杭州\"}");

        ApprovalFormEntity forged = form(11, "2026-11-20", "2026-11-21",
                "{\"durationMinutes\":1}");
        ApprovalAttendanceMinutesUtils.attach(forged);
        assertThat(forged.getExt()).isNull();

        ApprovalFormEntity leave = form(9, "2026-11-25", null, "{\"hours\":2}");
        ApprovalAttendanceMinutesUtils.attach(leave);
        assertThat(leave.getExt()).isEqualTo("{\"hours\":2}");
    }

    @Test
    @DisplayName("切片2 请假按小时(回落直减): 周五 14:00 → 周一 10:00 = 4080 (68h, 未挂组/无窗口值回落); 单日落 ext.durationMinutes")
    void leaveHourMinutes() {
        ApprovalFormEntity crossDay = form(9, "2026-11-20", "2026-11-23",
                "{\"hours\":68,\"startTime\":\"14:00\",\"endTime\":\"10:00\"}");
        assertThat(ApprovalAttendanceMinutesUtils.attachLeave(crossDay, true, null, 900, null))
                .isEqualTo(4080);
        assertThat(crossDay.getExt()).contains("\"durationMinutes\":4080")
                .doesNotContain("durationDays");

        ApprovalFormEntity noTimes = form(9, "2026-11-20", null, "{\"hours\":2}");
        assertThat(ApprovalAttendanceMinutesUtils.attachLeave(noTimes, true, null, 900, null)).isNull();
        assertThat(noTimes.getExt()).isEqualTo("{\"hours\":2}");
    }

    @Test
    @DisplayName("小时制窗口工时覆盖 (精算刀 2026-12-07): 窗口值优先于直减 —— 整天 09:00~18:00 直减 540, 窗口 450 落 ext")
    void leaveHourWindowOverride() {
        ApprovalFormEntity fullDay = form(9, "2026-11-25", null,
                "{\"hours\":7.5,\"startTime\":\"09:00\",\"endTime\":\"18:00\"}");
        assertThat(ApprovalAttendanceMinutesUtils.attachLeave(fullDay, true, 450, 900, null))
                .isEqualTo(450);
        assertThat(fullDay.getExt()).contains("\"durationMinutes\":450");
    }

    @Test
    @DisplayName("切片2 请假按天: 日历分钟与天数同时落 ext; 客户端伪造两个键被清除; hoursOf 0.1h 舍入")
    void leaveDayMinutesAndHours() {
        ApprovalFormEntity entity = form(9, "2026-11-27", null,
                "{\"durationMinutes\":1,\"durationDays\":9,\"hours\":1}");
        assertThat(ApprovalAttendanceMinutesUtils.attachLeave(entity, false, null, 450, BigDecimal.ONE))
                .isEqualTo(450);
        assertThat(entity.getExt()).contains("\"durationMinutes\":450").contains("\"durationDays\":1")
                .doesNotContain("\"durationDays\":9").doesNotContain("\"durationMinutes\":1")
                .contains("\"hours\":1");

        assertThat(ApprovalAttendanceMinutesUtils.hoursOf(4080)).isEqualByComparingTo("68");
        assertThat(ApprovalAttendanceMinutesUtils.hoursOf(25)).isEqualByComparingTo("0.4");
    }
}