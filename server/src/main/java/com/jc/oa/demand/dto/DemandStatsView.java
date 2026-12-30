package com.jc.oa.demand.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 月度统计视图 (GET /api/demand/stats, 读键 demandStats)。
 *
 * <p>口径 (任务计划 §3.2): 新增数 = 月内 submitted_at; 完成数 = 月内 closed_at;
 * 平均处理时长 = avg(finished_at − accepted_at) 按完成月取单; 平均生命周期 =
 * avg(closed_at − submitted_at) 按关闭月取已完成单; 按时率分母 = 已完成且有 due_date
 * (完成日期 ≤ 期望计按时, 空期望不计); 加权分 = Σ workload (轻 1/中 2/重 3);
 * 四维均分与综合分只统计已评价单 (rating_avg 非空), 综合分 = 四维均值保留 1 位。
 * 空分母的时长/按时率一律 {@code —}, 四维/综合分为 null (前端显 —), 加权分为 0。</p>
 */
public record DemandStatsView(
        long newCount,
        long doneCount,
        /** 平均处理时长 (小时, 1 位; 空分母 "—") */
        String avgHandleText,
        /** 平均生命周期 (天, 1 位; 空分母 "—") */
        String avgLifecycleText,
        /** 按时率 ("85%"; 分母 0 = "—") */
        String onTimeText,
        /** 按时完成单数 (分子) */
        long onTimeCount,
        /** 按时率分母 (已完成且有期望日期) */
        long onTimeBase,
        /** 加权分 Σ workload */
        long workloadScore,
        /** 响应速度均分 (1 位; 未评价 null) */
        BigDecimal ratingSpeed,
        /** 专业质量均分 */
        BigDecimal ratingProfessional,
        /** 沟通配合均分 */
        BigDecimal ratingCommunication,
        /** 整体满意度均分 */
        BigDecimal ratingOverall,
        /** 综合分 (四维均值 1 位; 未评价 null) */
        BigDecimal ratingAvg,
        /** 分类分布 (本月新增单按分类计数) */
        List<DemandStatsCatView> categories) {
}