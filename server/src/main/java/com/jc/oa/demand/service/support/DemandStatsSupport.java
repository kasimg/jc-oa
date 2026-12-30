package com.jc.oa.demand.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.DemandTexts;
import com.jc.oa.demand.dto.DemandStatsCatView;
import com.jc.oa.demand.dto.DemandStatsView;
import com.jc.oa.demand.entity.DemandMainEntity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 月度统计纯函数 (任务计划 §3.2 公式单源): 入参 = 月内候选行, 出参 = {@link DemandStatsView}。
 *
 * <p>取数 (范围/月份) 由 DemandStatsService 负责, 本类零 IO。分组口径:
 * 新增/分类分布按 submitted_at, 完成/生命周期/按时率/加权分/四维均分/综合分按 closed_at,
 * 平均处理时长按 finished_at (受理→完成本身, 不等验收)。空分母时长与按时率出「—」,
 * 四维/综合分 null (均分只统计已评价单), 加权分空集为 0。</p>
 */
public final class DemandStatsSupport {

    private DemandStatsSupport() {
    }

    /** 统计视图装配 (rows = 月窗口内可能命中的候选行) */
    public static DemandStatsView of(YearMonth month, List<DemandMainEntity> rows) {
        LocalDateTime start = DemandMonthSupport.start(month);
        LocalDateTime end = DemandMonthSupport.end(month);
        List<DemandMainEntity> added = rows.stream()
                .filter(r -> DemandMonthSupport.inWindow(r.getSubmittedAt(), start, end)).toList();
        List<DemandMainEntity> finished = rows.stream()
                .filter(r -> DemandMonthSupport.inWindow(r.getFinishedAt(), start, end)).toList();
        List<DemandMainEntity> closed = rows.stream()
                .filter(r -> DemandMonthSupport.inWindow(r.getClosedAt(), start, end)).toList();
        List<DemandMainEntity> rated = closed.stream()
                .filter(r -> r.getRatingAvg() != null).toList();
        List<DemandMainEntity> dueBase = closed.stream()
                .filter(r -> r.getDueDate() != null).toList();
        long onTime = dueBase.stream()
                .filter(r -> !r.getClosedAt().toLocalDate().isAfter(r.getDueDate())).count();
        return new DemandStatsView(added.size(), closed.size(),
                avgHandleText(finished), avgLifecycleText(closed),
                rateText(onTime, dueBase.size()), onTime, dueBase.size(),
                weighted(closed),
                dimAvg(rated, DemandMainEntity::getRatingSpeed),
                dimAvg(rated, DemandMainEntity::getRatingProfessional),
                dimAvg(rated, DemandMainEntity::getRatingCommunication),
                dimAvg(rated, DemandMainEntity::getRatingOverall),
                overallAvg(rated), categories(added));
    }

    /** 平均处理时长: avg(finished_at − accepted_at), 单位小时 1 位; 空分母 "—" */
    private static String avgHandleText(List<DemandMainEntity> finished) {
        List<Long> minutes = finished.stream()
                .filter(r -> r.getAcceptedAt() != null)
                .map(r -> Duration.between(r.getAcceptedAt(), r.getFinishedAt()).toMinutes())
                .toList();
        return averageText(minutes, DemandTexts.FMT_HOURS, DemandConstants.MINUTES_PER_HOUR);
    }

    /** 平均生命周期: avg(closed_at − submitted_at), 单位天 1 位; 空分母 "—" */
    private static String avgLifecycleText(List<DemandMainEntity> closed) {
        List<Long> minutes = closed.stream()
                .filter(r -> r.getSubmittedAt() != null)
                .map(r -> Duration.between(r.getSubmittedAt(), r.getClosedAt()).toMinutes())
                .toList();
        return averageText(minutes, DemandTexts.FMT_DAYS, DemandConstants.MINUTES_PER_DAY);
    }

    /** 均值文案 (单位换算后 1 位小数; 空集 "—") */
    private static String averageText(List<Long> values, String fmt, long minutesPerUnit) {
        if (values.isEmpty()) {
            return DemandConstants.STATS_NONE;
        }
        double avg = values.stream().mapToLong(Long::longValue).average().orElse(0);
        return String.format(Locale.ROOT, fmt, avg / minutesPerUnit);
    }

    /** 按时率文案 ("85%"; 分母 0 = "—") */
    private static String rateText(long onTime, long base) {
        if (base <= 0) {
            return DemandConstants.STATS_NONE;
        }
        return String.format(Locale.ROOT, DemandConstants.FMT_RATE, 100.0 * onTime / base);
    }

    /** 加权分: Σ workload (轻 1/中 2/重 3, 码即权重; 空值不计) */
    private static long weighted(List<DemandMainEntity> closed) {
        return closed.stream().mapToLong(r -> r.getWorkload() == null ? 0 : r.getWorkload()).sum();
    }

    /** 单维均分 (已评价单; 1 位 HALF_UP; 空集 null) */
    private static BigDecimal dimAvg(List<DemandMainEntity> rated,
            Function<DemandMainEntity, Integer> getter) {
        List<Integer> values = rated.stream().map(getter).filter(Objects::nonNull).toList();
        if (values.isEmpty()) {
            return null;
        }
        BigDecimal sum = values.stream().map(BigDecimal::valueOf)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(values.size()), 1, RoundingMode.HALF_UP);
    }

    /** 综合分 = 四维均值 (原始分求和 / 4n, 1 位 HALF_UP; 空集 null) */
    private static BigDecimal overallAvg(List<DemandMainEntity> rated) {
        long count = rated.size();
        if (count == 0) {
            return null;
        }
        long sum = rated.stream().mapToLong(r -> intOf(r.getRatingSpeed()) + intOf(r.getRatingProfessional())
                + intOf(r.getRatingCommunication()) + intOf(r.getRatingOverall())).sum();
        return BigDecimal.valueOf(sum)
                .divide(BigDecimal.valueOf(count * DemandConstants.RATING_DIMS), 1, RoundingMode.HALF_UP);
    }

    private static long intOf(Integer value) {
        return value == null ? 0 : value;
    }

    /** 分类分布: 本月新增单按分类计数, 数量降序、同数分类名升序 */
    private static List<DemandStatsCatView> categories(List<DemandMainEntity> added) {
        Map<String, Long> counts = added.stream()
                .collect(Collectors.groupingBy(r -> OaTexts.text(r.getCategory()), Collectors.counting()));
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(e -> new DemandStatsCatView(e.getKey(), e.getValue()))
                .toList();
    }
}