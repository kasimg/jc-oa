package com.jc.oa.stats.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.stats.DashboardConstants;
import com.jc.oa.stats.dto.PersonnelStatsReadResult.DeptItem;
import com.jc.oa.stats.dto.PersonnelStatsReadResult.StatusItem;
import com.jc.oa.stats.dto.PersonnelStatsReadResult.TrendItem;
import com.jc.oa.stats.dto.PersonnelStatsReadResult.View;
import com.jc.oa.stats.dto.PersonnelStatsReadResult.WorkTypeItem;
import com.jc.oa.stats.mapper.DashboardEmployeeRefMapper;
import com.jc.oa.hros.personnel.service.PersonnelVocabularyQuery;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事仪表盘统计读服务 (纯聚合读): 部门在职人数分布 + 在职状态五档分布 + 用工性质五档分布 +
 * 近 N 自然月入离职趋势 (缺省 6, 年度分析取 12)。看板/报表口径: 全公司汇总, 不按账号数据范围裁
 * (governance §12.2; 列表页头卡才跟列表收窄)。
 * 全部走本域 {@link DashboardEmployeeRefMapper} 一条聚合 SQL (红线 D19: 聚合禁 Java 内存拼大表);
 * 状态/性质词表经人事词表窗口 {@link PersonnelVocabularyQuery} 取 (文案单源在归属域枚举, 各档 0 也出行);
 * 趋势月桶由本服务补 0, SQL 只回有数据的月。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class DashboardPersonnelStatsQueryService {

    private final DashboardEmployeeRefMapper employeeRefMapper;
    private final PersonnelVocabularyQuery personnelVocabulary;

    public View personnelStats(int months) {
        int safeMonths = Math.min(Math.max(months, 1), DashboardConstants.TREND_MONTHS_MAX);
        return new View(deptDistribution(), statusDistribution(), workTypeDistribution(),
                hireLeaveTrend(safeMonths));
    }

    /** 部门在职人数分布 (在职口径同工作台; 未挂部门/部门已删折空串名, 无在职成员部门 SQL 已剔除) */
    private List<DeptItem> deptDistribution() {
        return employeeRefMapper.deptDistribution(
                        DashboardConstants.WORK_STATUS_ONJOB_MIN, DashboardConstants.WORK_STATUS_ONJOB_MAX)
                .stream()
                .map(r -> new DeptItem(OaTexts.text(r.departmentId()), OaTexts.text(r.deptName()), r.cnt()))
                .toList();
    }

    /** 在职状态分布 (统计用状态清单五档: 未填写/试用/正式/待离职/已离职, 剔除放弃入职 -2, 0 也出行 ——
     *  清单经词表窗口取, 与 personnel/employee-stats 同一份) */
    private List<StatusItem> statusDistribution() {
        Map<Integer, Long> counts = employeeRefMapper.countByStatus().stream()
                .collect(Collectors.toMap(DashboardEmployeeRefMapper.StatusCountRow::workStatus,
                        DashboardEmployeeRefMapper.StatusCountRow::cnt));
        return personnelVocabulary.statsWorkStatuses().stream()
                .map(v -> new StatusItem(v.code(), v.text(), counts.getOrDefault(v.code(), 0L)))
                .toList();
    }

    /** 在职用工性质分布 (work_type 五档全量, 0 也出行 —— 枚举文案单源) */
    private List<WorkTypeItem> workTypeDistribution() {
        Map<Integer, Long> counts = employeeRefMapper.workTypeDistribution(
                        DashboardConstants.WORK_STATUS_ONJOB_MIN, DashboardConstants.WORK_STATUS_ONJOB_MAX)
                .stream()
                .collect(Collectors.toMap(DashboardEmployeeRefMapper.WorkTypeCountRow::workType,
                        DashboardEmployeeRefMapper.WorkTypeCountRow::cnt));
        return personnelVocabulary.workTypes().stream()
                .map(v -> new WorkTypeItem(v.code(), v.text(), counts.getOrDefault(v.code(), 0L)))
                .toList();
    }

    /**
     * 近 N 自然月入离职趋势 (含当月, 月键升序补 0): 入职按 hire_date、离职按已确认单 leave_date。
     * 窗口起点 = 当月往前推 months-1 个月的 1 号; 止点 = 今日 (东八区单点, 无未来月)。
     */
    private List<TrendItem> hireLeaveTrend(int months) {
        LocalDate today = OaTime.today();
        YearMonth lastMonth = YearMonth.from(today);
        YearMonth firstMonth = lastMonth.minusMonths(months - 1L);
        LocalDate windowStart = firstMonth.atDay(1);
        Map<String, Long> hires = toMonthMap(employeeRefMapper.hiresByMonth(windowStart, today));
        Map<String, Long> leaves = toMonthMap(employeeRefMapper.leavesByMonth(
                DashboardConstants.LEAVE_CONFIRMED, windowStart, today));
        List<TrendItem> buckets = new ArrayList<>(months);
        for (int i = 0; i < months; i++) {
            String key = firstMonth.plusMonths(i).format(OaTime.MONTH);
            buckets.add(new TrendItem(key, hires.getOrDefault(key, 0L), leaves.getOrDefault(key, 0L)));
        }
        return buckets;
    }

    /** 月桶行 → (月键 → 计数) Map (私有装配, 不外泄 Map 出参 —— ArchUnit 零 Map 出参) */
    private Map<String, Long> toMonthMap(List<DashboardEmployeeRefMapper.TrendMonthRow> rows) {
        return rows.stream().collect(Collectors.toMap(
                DashboardEmployeeRefMapper.TrendMonthRow::trendMonth,
                DashboardEmployeeRefMapper.TrendMonthRow::cnt, (a, b) -> a));
    }
}
