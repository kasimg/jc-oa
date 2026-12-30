package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollSelfSlipsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchRowView;
import com.jc.oa.hros.payroll.dto.PayrollSlipFeedbacksReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipStatsReadResult;
import com.jc.oa.hros.payroll.entity.PayrollSlipBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipRowEntity;
import com.jc.oa.hros.payroll.enums.PayrollSlipBatchStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipConfirmStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollSlipBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipRowMapper;
import com.jc.oa.hros.payroll.mapping.PayrollSlipMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.dto.PayrollItemView;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;

/**
 * 工资条读服务 (刀8 V157): 批分页 (年月/状态过滤) + 批详情 (批行 + 确认统计) +
 * 反馈台账 (跨批投影) + 发放统计 (statistic.month 形态) + 门户本人已发工资条。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollSlipQueryService {

    private final PayrollSlipBatchMapper batchMapper;
    private final PayrollSlipRowMapper rowMapper;
    private final PayrollQueryService queryService;
    private final OrgDataScopeService dataScope;

    /** 批分页 (year/month/status 等值过滤, 非法折未筛选; id 倒序; 行含确认/异议计数) */
    public PageView<PayrollSlipBatchRowView> batchesPage(String rawYear, String rawMonth,
            String rawStatus, long page, long size) {
        Integer year = intOrNull(rawYear);
        Integer month = intOrNull(rawMonth);
        Integer status = PayrollSlipBatchStatusEnum.ofCode(intOrNull(rawStatus)) == null
                ? null : intOrNull(rawStatus);
        Page<PayrollSlipBatchEntity> result = batchMapper.selectPage(
                PageSupport.of(page, size),
                PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipBatchEntity>lambdaQuery()
                        .eq(year != null, PayrollSlipBatchEntity::getStatYear, year)
                        .eq(month != null, PayrollSlipBatchEntity::getStatMonth, month)
                        .eq(status != null, PayrollSlipBatchEntity::getStatus, status)
                        .orderByDesc(PayrollSlipBatchEntity::getId), PayrollSlipBatchEntity::getZone));
        List<PayrollSlipBatchRowView> rows = result.getRecords().stream()
                .map(this::batchRowWithCounts).toList();
        return PageView.of(result.getTotal(), result.getCurrent(), result.getSize(), rows);
    }

    /** 批详情 (批不存在 SAL-1086; 批行明细 + 确认统计) */
    public PayrollSlipBatchReadResult.BatchDetailView batchDetail(Long batchId) {
        PayrollSlipBatchEntity batch = PayrollErrorCode.SLIP_BATCH_NOT_FOUND.require(
                PayrollZoneSqlSupport.selectById(batchMapper, PayrollSlipBatchEntity::getId,
                        PayrollSlipBatchEntity::getZone, batchId));
        List<PayrollSlipRowEntity> slipRows = rowsOf(batch.getId());
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        Map<Long, String> employeeNames = employeeNames();
        List<PayrollSlipBatchReadResult.SlipRow> slips = slipRows.stream()
                .filter(r -> visible == null || visible.contains(r.getEmployeeId()))
                .map(r -> PayrollSlipMapping.slipRow(r,
                        employeeNames.getOrDefault(r.getEmployeeId(),
                                PayrollConstants.EMPLOYEE_DELETED_TEXT)))
                .toList();
        // 确认统计 = 操作对象汇总, 整批口径不裁: 发送/删除作用于整批, 操作人须见整批合计 (不归列表页头规则, governance §12.2)
        return PayrollSlipMapping.slipBatchDetail(batch, slips, statisticsOf(slipRows));
    }

    /** 反馈台账 (跨已发送批投影; year/employeeId/handled 过滤, 非法折未筛选; 反馈时间倒序) */
    public List<PayrollSlipFeedbacksReadResult.FeedbackRow> feedbacks(String rawYear,
            String rawEmployeeId, String rawHandled) {
        Integer year = intOrNull(rawYear);
        Long employeeId = OrgIdUtils.parseOrNull(rawEmployeeId);
        Boolean handled = parseHandled(rawHandled);
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return List.of();
        }
        Map<Long, String> employeeNames = employeeNames();
        Map<Long, PayrollSlipBatchEntity> batches = batchIndex();
        return rowMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipRowEntity>lambdaQuery()
                        .eq(PayrollSlipRowEntity::getConfirmStatus,
                                PayrollSlipConfirmStatusEnum.DISPUTED.code())
                        .eq(handled != null, PayrollSlipRowEntity::getFeedbackHandled, handled)
                        .eq(employeeId != null, PayrollSlipRowEntity::getEmployeeId, employeeId)
                        .orderByDesc(PayrollSlipRowEntity::getId), PayrollSlipRowEntity::getZone))
                .stream()
                .filter(r -> visible == null || visible.contains(r.getEmployeeId()))
                .filter(r -> year == null || year.equals(
                        batches.get(r.getBatchId()) == null ? null : batches.get(r.getBatchId()).getStatYear()))
                .map(r -> {
                    PayrollSlipBatchEntity batch = batches.get(r.getBatchId());
                    return PayrollSlipMapping.feedbackRow(r,
                            batch == null ? OaConstants.EMPTY : batch.getName(),
                            batch == null ? null : batch.getStatYear(),
                            batch == null ? null : batch.getStatMonth(),
                            employeeNames.getOrDefault(r.getEmployeeId(),
                                    PayrollConstants.EMPLOYEE_DELETED_TEXT));
                }).toList();
    }

    /** 发放统计 (指定年 12 月逐月计数; 口径 = 已发送批; 无批月份不出行) */
    public List<PayrollSlipStatsReadResult.MonthStatRow> stats(String rawYear) {
        // 报表口径不裁: 发放统计页签 = 年度逐月汇总报表 (governance §12.2「看板、报表类汇总不按范围裁」)
        Integer year = intOrNull(rawYear);
        List<PayrollSlipBatchEntity> sentBatches = batchMapper.selectList(
                PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipBatchEntity>lambdaQuery()
                        .eq(year != null, PayrollSlipBatchEntity::getStatYear, year)
                        .eq(PayrollSlipBatchEntity::getStatus,
                                PayrollSlipBatchStatusEnum.SENT.code()), PayrollSlipBatchEntity::getZone));
        if (sentBatches.isEmpty()) {
            return List.of();
        }
        Map<Integer, List<PayrollSlipBatchEntity>> byMonth = sentBatches.stream()
                .collect(Collectors.groupingBy(PayrollSlipBatchEntity::getStatMonth,
                        LinkedHashMap::new, Collectors.toList()));
        List<PayrollSlipStatsReadResult.MonthStatRow> rows = new ArrayList<>();
        for (Map.Entry<Integer, List<PayrollSlipBatchEntity>> entry : byMonth.entrySet()) {
            rows.add(monthStat(entry.getKey(), entry.getValue()));
        }
        return rows;
    }

    /** 门户本人工资条 (仅已发送批; 年月倒序; 每月仅展示最新一条发送记录，历史行保留在批记录中) */
    public List<PayrollSelfSlipsReadResult.SelfSlipRow> selfSlips(Long selfEmployeeId) {
        Set<Long> carrierIds = carrierIds();
        Map<Long, PayrollSlipBatchEntity> sentBatches = batchMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipBatchEntity>lambdaQuery()
                                .eq(PayrollSlipBatchEntity::getStatus,
                                        PayrollSlipBatchStatusEnum.SENT.code()), PayrollSlipBatchEntity::getZone))
                .stream()
                .collect(Collectors.toMap(PayrollSlipBatchEntity::getId, Function.identity(), (a, b) -> a));
        Set<YearMonth> seenPeriods = new HashSet<>();
        return rowMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipRowEntity>lambdaQuery()
                        .eq(PayrollSlipRowEntity::getEmployeeId, selfEmployeeId)
                        .orderByDesc(PayrollSlipRowEntity::getId), PayrollSlipRowEntity::getZone))
                .stream()
                .filter(r -> sentBatches.containsKey(r.getBatchId()))
                .sorted(Comparator.<PayrollSlipRowEntity, Integer>comparing(
                                r -> sentBatches.get(r.getBatchId()).getStatYear(), Comparator.reverseOrder())
                        .thenComparing(r -> sentBatches.get(r.getBatchId()).getStatMonth(), Comparator.reverseOrder())
                        .thenComparing(r -> sentBatches.get(r.getBatchId()).getSentAt(),
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(PayrollSlipRowEntity::getId, Comparator.reverseOrder()))
                .filter(r -> {
                    PayrollSlipBatchEntity b = sentBatches.get(r.getBatchId());
                    return seenPeriods.add(YearMonth.of(b.getStatYear(), b.getStatMonth()));
                })
                .map(r -> PayrollSlipMapping.selfSlipRow(r, sentBatches.get(r.getBatchId()),
                        selfItems(r.getItemValues(), carrierIds)))
                .toList();
    }

    // ==== 小件 ====

    private PayrollSlipBatchRowView batchRowWithCounts(PayrollSlipBatchEntity batch) {
        List<PayrollSlipRowEntity> slipRows = rowsOf(batch.getId());
        return PayrollSlipMapping.slipBatchRow(batch, countOf(slipRows,
                        PayrollSlipConfirmStatusEnum.CONFIRMED.code()),
                countOf(slipRows, PayrollSlipConfirmStatusEnum.DISPUTED.code()));
    }

    private PayrollSlipStatsReadResult.MonthStatRow monthStat(int month,
            List<PayrollSlipBatchEntity> batches) {
        List<Long> batchIds = batches.stream().map(PayrollSlipBatchEntity::getId).toList();
        List<PayrollSlipRowEntity> slipRows = batchIds.size() == 1 ? rowsOf(batchIds.get(0))
                : rowMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipRowEntity>lambdaQuery()
                        .in(PayrollSlipRowEntity::getBatchId, batchIds), PayrollSlipRowEntity::getZone));
        int statYear = batches.get(0).getStatYear();
        return PayrollSlipMapping.monthStat(statYear, month, batches.size(), slipRows.size(),
                countOf(slipRows, PayrollSlipConfirmStatusEnum.CONFIRMED.code()),
                countOf(slipRows, PayrollSlipConfirmStatusEnum.DISPUTED.code()),
                countOf(slipRows, PayrollSlipConfirmStatusEnum.UNCONFIRMED.code()));
    }

    private PayrollSlipBatchReadResult.ConfirmStatistics statisticsOf(List<PayrollSlipRowEntity> slipRows) {
        BigDecimal netTotal = slipRows.stream()
                .map(r -> r.getNetAmount() == null ? BigDecimal.ZERO : r.getNetAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PayrollSlipBatchReadResult.ConfirmStatistics(
                countOf(slipRows, PayrollSlipConfirmStatusEnum.CONFIRMED.code()),
                countOf(slipRows, PayrollSlipConfirmStatusEnum.DISPUTED.code()),
                countOf(slipRows, PayrollSlipConfirmStatusEnum.UNCONFIRMED.code()),
                netTotal);
    }

    /** 工资条列 = 快照列去掉纯载体列 (1a 刀 V248: 基数项四布尔全关, 只是引擎入参, 不上工资条) */
    private List<PayrollSelfSlipsReadResult.SlipItem> selfItems(String itemValues, Set<Long> carrierIds) {
        return PayrollCalcSupport.readColumns(itemValues)
                .stream()
                .filter(c -> !carrierIds.contains(c.itemId()))
                .map(c -> PayrollSlipMapping.slipItem(c.itemId(), c.itemName(), c.amount()))
                .toList();
    }

    /** 纯载体项目 id 集 (D36: 每次现查项目设置, 不做进程级缓存; 判据 = 四布尔全关, 基数项一类) */
    private Set<Long> carrierIds() {
        return queryService.itemList().stream()
                .filter(v -> !on(v.includeGross()) && !on(v.taxable())
                        && !on(v.includeNet()) && !on(v.includeCost()))
                .map(PayrollItemView::id)
                .collect(Collectors.toSet());
    }

    private static boolean on(Boolean flag) {
        return Boolean.TRUE.equals(flag);
    }

    private long countOf(List<PayrollSlipRowEntity> slipRows, int confirmStatus) {
        return slipRows.stream()
                .filter(r -> r.getConfirmStatus() != null
                        && r.getConfirmStatus() == confirmStatus)
                .count();
    }

    private List<PayrollSlipRowEntity> rowsOf(Long batchId) {
        return rowMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipRowEntity>lambdaQuery()
                .eq(PayrollSlipRowEntity::getBatchId, batchId)
                .orderByAsc(PayrollSlipRowEntity::getEmployeeId), PayrollSlipRowEntity::getZone));
    }

    private Map<Long, String> employeeNames() {
        return queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(PayrollEmployeeRefMapper.EmployeeRow::employeeId,
                        r -> OaTexts.text(r.empName()), (a, b) -> a));
    }

    private Map<Long, PayrollSlipBatchEntity> batchIndex() {
        return batchMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipBatchEntity>lambdaQuery(),
                        PayrollSlipBatchEntity::getZone)).stream()
                .collect(Collectors.toMap(PayrollSlipBatchEntity::getId, Function.identity(), (a, b) -> a));
    }

    private Boolean parseHandled(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        return OaTexts.text(raw)
                .equals(PayrollConstants.HANDLED_FILTER_TRUE) ? Boolean.TRUE : Boolean.FALSE;
    }

    private Integer intOrNull(String raw) {
        Long v = OrgIdUtils.parseOrNull(raw);
        return v == null ? null : v.intValue();
    }
}
