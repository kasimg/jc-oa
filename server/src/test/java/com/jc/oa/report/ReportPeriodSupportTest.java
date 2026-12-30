package com.jc.oa.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jc.oa.report.service.support.ReportPeriodSupport;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 周期口径单点测试 (纯静态, 不连库): 起点解析三态 / 当前周期归属 / 窗口开闭。
 * 口径: 周期 = 当日 &lt;起点&gt; – 次日 &lt;起点&gt;; 起点前 = 昨天的周期还开着。
 */
class ReportPeriodSupportTest {

    private static final LocalTime START = LocalTime.of(9, 30);

    @Test
    @DisplayName("起点解析: 空白回落默认 17:50, 合法原样, 形状非法炸 REPORT-1009")
    void startTimeParses() {
        assertThat(ReportPeriodSupport.startTime(null))
                .isEqualTo(LocalTime.parse(ReportConstants.DEFAULT_PERIOD_START));
        assertThat(ReportPeriodSupport.startTime("  "))
                .isEqualTo(LocalTime.parse(ReportConstants.DEFAULT_PERIOD_START));
        assertThat(ReportPeriodSupport.startTime("08:15")).isEqualTo(LocalTime.of(8, 15));
        assertThatThrownBy(() -> ReportPeriodSupport.startTime("9:30"))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> ReportPeriodSupport.startTime("不是时间"))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("当前周期归属: 起点前算昨天, 起点起算今天, 起点整点算今天")
    void currentPeriodDate() {
        LocalDateTime before = LocalDateTime.of(2026, 11, 3, 9, 29);
        LocalDateTime exact = LocalDateTime.of(2026, 11, 3, 9, 30);
        LocalDateTime after = LocalDateTime.of(2026, 11, 3, 23, 0);
        assertThat(ReportPeriodSupport.currentPeriodDate(before, START))
                .isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(ReportPeriodSupport.currentPeriodDate(exact, START))
                .isEqualTo(LocalDate.of(2026, 11, 3));
        assertThat(ReportPeriodSupport.currentPeriodDate(after, START))
                .isEqualTo(LocalDate.of(2026, 11, 3));
    }

    @Test
    @DisplayName("窗口开闭: 未到起点未开; 周期在次日起点关账, 关账后才计入应交")
    void openAndClosed() {
        LocalDateTime at8 = LocalDateTime.of(2026, 11, 3, 8, 0);
        LocalDateTime atNoon = LocalDateTime.of(2026, 11, 3, 12, 0);
        LocalDateTime nextMorning = LocalDateTime.of(2026, 11, 4, 9, 31);
        assertThat(ReportPeriodSupport.isOpen(at8, START)).isFalse();
        assertThat(ReportPeriodSupport.isOpen(atNoon, START)).isTrue();
        LocalDate period = LocalDate.of(2026, 11, 2); // 该周期 11-03 09:30 关账
        assertThat(ReportPeriodSupport.isClosed(at8, period, START)).isFalse();
        assertThat(ReportPeriodSupport.isClosed(atNoon, period, START)).isTrue();
        assertThat(ReportPeriodSupport.isClosed(nextMorning, period, START)).isTrue();
    }
}
