package com.jc.oa.hros.personnel.util;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工龄/司龄纯函数面 (计划 §3.1 边界表): 三档文案阈值 (29/30/359/360 天) + 工作经历最早
 * 开始日忽略空值与晚于今天的行。基准日固定 2026-12-23。
 */
class PersonnelAgeUtilsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    @Test
    @DisplayName("三档文案: <30 天 N天 / <360 天 N个月 / >=360 天 N年 (向下取整)")
    void formatTiers() {
        assertThat(PersonnelAgeUtils.format(LocalDate.of(2026, 12, 23), TODAY)).isEqualTo("0天");
        assertThat(PersonnelAgeUtils.format(LocalDate.of(2026, 11, 24), TODAY)).isEqualTo("29天");
        assertThat(PersonnelAgeUtils.format(LocalDate.of(2026, 11, 23), TODAY)).isEqualTo("1个月");
        assertThat(PersonnelAgeUtils.format(LocalDate.of(2025, 12, 29), TODAY)).isEqualTo("11个月");
        assertThat(PersonnelAgeUtils.format(LocalDate.of(2025, 12, 28), TODAY)).isEqualTo("1年");
        assertThat(PersonnelAgeUtils.format(LocalDate.of(2024, 12, 23), TODAY)).isEqualTo("2年");
    }

    @Test
    @DisplayName("空起点/空基准日 → 空串; 起点晚于基准日按 0 天")
    void nullAndFutureBoundaries() {
        assertThat(PersonnelAgeUtils.format(null, TODAY)).isEmpty();
        assertThat(PersonnelAgeUtils.format(LocalDate.of(2026, 1, 1), null)).isEmpty();
        assertThat(PersonnelAgeUtils.format(LocalDate.of(2026, 12, 24), TODAY)).isEqualTo("0天");
    }

    @Test
    @DisplayName("工作经历最早开始日: 忽略 null 与未来行, 多行取最早")
    void earliestStartFiltersNullAndFuture() {
        List<LocalDate> starts = Arrays.asList(
                LocalDate.of(2022, 5, 1), LocalDate.of(2019, 3, 1), null,
                LocalDate.of(2027, 1, 1));
        assertThat(PersonnelAgeUtils.earliestStart(starts, TODAY))
                .isEqualTo(LocalDate.of(2019, 3, 1));
        assertThat(PersonnelAgeUtils.earliestStart(
                Arrays.asList(null, LocalDate.of(2027, 1, 1)), TODAY)).isNull();
        assertThat(PersonnelAgeUtils.earliestStart(List.of(), TODAY)).isNull();
        assertThat(PersonnelAgeUtils.earliestStart(null, TODAY)).isNull();
    }

    @Test
    @DisplayName("年资档整年数: 累计天数 ÷ 360 向下取整; 空/晚于基准日 → 0")
    void yearsByDaysTiers() {
        assertThat(PersonnelAgeUtils.yearsByDays(null, TODAY)).isZero();
        assertThat(PersonnelAgeUtils.yearsByDays(TODAY, TODAY)).isZero();
        assertThat(PersonnelAgeUtils.yearsByDays(LocalDate.of(2025, 12, 29), TODAY)).isZero();
        assertThat(PersonnelAgeUtils.yearsByDays(LocalDate.of(2025, 12, 28), TODAY)).isEqualTo(1);
        assertThat(PersonnelAgeUtils.yearsByDays(LocalDate.of(2015, 12, 31),
                LocalDate.of(2025, 12, 31))).isEqualTo(10);
        assertThat(PersonnelAgeUtils.yearsByDays(LocalDate.of(2026, 1, 1),
                LocalDate.of(2025, 12, 31))).isZero();
    }

    @Test
    @DisplayName("手改文本取「年」数: 3年6个月→3, 8年→8, 无年→0, 小数取整")
    void manualYearsParsing() {
        assertThat(PersonnelAgeUtils.manualYears("3年6个月")).isEqualTo(3);
        assertThat(PersonnelAgeUtils.manualYears("8年")).isEqualTo(8);
        assertThat(PersonnelAgeUtils.manualYears("6个月")).isZero();
        assertThat(PersonnelAgeUtils.manualYears("15天")).isZero();
        assertThat(PersonnelAgeUtils.manualYears("0.5年")).isZero();
        assertThat(PersonnelAgeUtils.manualYears("8.9年")).isEqualTo(8);
        assertThat(PersonnelAgeUtils.manualYears(null)).isZero();
        assertThat(PersonnelAgeUtils.manualYears("")).isZero();
    }
}