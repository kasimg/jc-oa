package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.dto.BasePayrollBatchCandidateView;
import com.jc.oa.hros.payroll.dto.BasePayrollLedgerAggView;
import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView;
import com.jc.oa.hros.payroll.dto.BasePerfRuleLogView;
import com.jc.oa.hros.payroll.dto.BasePerfRuleView;
import com.jc.oa.hros.payroll.dto.PayrollArchiveReadResult;
import com.jc.oa.hros.payroll.dto.PayrollBaseAttGroupOptionView;
import com.jc.oa.hros.payroll.dto.PayrollBaseRosterArchiveView;
import com.jc.oa.hros.payroll.dto.PayrollGroupDetailView;
import com.jc.oa.hros.payroll.dto.PayrollGroupOptionView;
import com.jc.oa.hros.payroll.dto.PayrollItemView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyDetailView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyEditLogRowView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyGridRowView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyPeriodView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyRowView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyStatsView;
import com.jc.oa.hros.payroll.dto.PayrollOpLogRowView;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchReadResult;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchRowView;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchRowView;
import com.jc.oa.hros.payroll.dto.PayrollSlipFeedbacksReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipStatsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.dto.PayrollTemplateView;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.service.support.PayrollBaseLedgerQuerySupport;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地薪酬只读门面 (V463 ticket 07):
 * 仅供 baseoperating 域经权限与基地访问范围鉴权后调用，自动注入 (zone=2, base_id) 上下文，
 * 严守跨基地、跨区隔离且不受 HQ OrgDataScopeService 剪裁。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PayrollBaseOperatingQuery {

    private final PayrollQueryService queryService;
    private final PayrollArchiveQueryService archiveQueryService;
    private final PayrollMonthlyQueryService monthlyQueryService;
    private final PayrollMonthlyGridQueryService monthlyGridQueryService;
    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final BasePerfRuleQueryService perfRuleQueryService;
    private final BasePayrollPerfSnapshotQueryService perfSnapshotService;
    private final PayrollSlipQueryService slipQueryService;
    private final PayrollPayQueryService payQueryService;
    private final PayrollBaseBatchQueryService baseBatchQueryService;
    private final PayrollBaseLedgerQuerySupport ledgerQuerySupport;
    private final PayrollConfigTableQueryService configTableQuery;
    private final PayrollMonthlyTableQueryService monthlyTableQuery;
    private final PayrollArchiveGridTableQueryService archiveGridTableQuery;
    private final PayrollBaseTableQueryService baseTableQuery;

    public List<PayrollItemView> items(String readKey, long baseId, PayrollTableQueryParams q) {
        return PayrollZoneHolder.callBase(baseId,
                () -> configTableQuery.items(readKey, q.colFilters(), q.sortKey(), q.sortDir()));
    }

    public TableFacetResult itemsFacets(String readKey, long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return PayrollZoneHolder.callBase(baseId,
                () -> configTableQuery.itemsFacets(readKey, q.colFilters(), facetCol, facetKw, limit));
    }

    public PageView<PayrollTemplateView> templates(String readKey, long baseId,
            PayrollTableQueryParams q, long page, long size) {
        return PayrollZoneHolder.callBase(baseId, () -> configTableQuery.templates(readKey,
                q.keyword(), q.colFilters(), q.sortKey(), q.sortDir(), page, size));
    }

    public TableFacetResult templatesFacets(String readKey, long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return PayrollZoneHolder.callBase(baseId, () -> configTableQuery.templatesFacets(readKey,
                q.keyword(), q.colFilters(), facetCol, facetKw, limit));
    }

    public List<PayrollTemplateView> templateOptions(long baseId) {
        return PayrollZoneHolder.callBase(baseId, queryService::templateOptions);
    }

    public PayrollTemplateView templateDetail(long baseId, Long id) {
        return PayrollZoneHolder.callBase(baseId, () -> queryService.templateDetail(id));
    }

    public List<PayrollGroupOptionView> groupOptions(long baseId) {
        return PayrollZoneHolder.callBase(baseId, queryService::groupOptions);
    }

    public List<PayrollBaseAttGroupOptionView> attGroupOptions(long baseId) {
        return PayrollZoneHolder.callBase(baseId, () -> attendanceRefMapper.baseAttGroups(baseId).stream()
                .map(r -> new PayrollBaseAttGroupOptionView(r.id(), OaTexts.text(r.name()), r.enabled()))
                .toList());
    }

    public PayrollGroupDetailView groupDetail(long baseId, Long id, Long attendanceGroupId) {
        return PayrollZoneHolder.callBase(baseId, () -> queryService.groupDetail(id, attendanceGroupId));
    }

    public PageView<PayrollBaseRosterArchiveView> rosterArchives(String readKey, long baseId,
            PayrollTableQueryParams q, long page, long size) {
        return PayrollZoneHolder.callBase(baseId, () -> baseTableQuery.rosterArchives(readKey, baseId,
                q.keyword(), q.colFilters(), q.sortKey(), q.sortDir(), page, size));
    }

    public TableFacetResult rosterArchivesFacets(String readKey, long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return PayrollZoneHolder.callBase(baseId, () -> baseTableQuery.rosterArchivesFacets(readKey, baseId,
                q.keyword(), q.colFilters(), facetCol, facetKw, limit));
    }

    public PayrollArchiveGridQueryService.GridPage archiveGrid(String readKey, long baseId,
            Long groupId, Integer year, Integer month, PayrollTableQueryParams q, long page, long size) {
        return PayrollZoneHolder.callBase(baseId, () -> archiveGridTableQuery.archiveGrid(readKey, groupId,
                year, month, q.keyword(), null, q.colFilters(), q.sortKey(), q.sortDir(), page, size));
    }

    public TableFacetResult archiveGridFacets(String readKey, long baseId, Long groupId, Integer year,
            Integer month, PayrollTableQueryParams q, String facetCol, String facetKw, Integer limit) {
        return PayrollZoneHolder.callBase(baseId, () -> archiveGridTableQuery.archiveGridFacets(readKey,
                groupId, year, month, q.keyword(), null, q.colFilters(), facetCol, facetKw, limit));
    }

    public PayrollArchiveReadResult.ArchiveDetailView archiveDetail(long baseId, Long employeeId) {
        return PayrollZoneHolder.callBase(baseId, () -> archiveQueryService.archiveDetail(employeeId));
    }

    public PageView<PayrollMonthlyRowView> monthlies(String readKey, long baseId,
            PayrollTableQueryParams q, long page, long size) {
        return PayrollZoneHolder.callBase(baseId, () -> monthlyTableQuery.monthlies(readKey, q, page, size));
    }

    public TableFacetResult monthliesFacets(String readKey, long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return PayrollZoneHolder.callBase(baseId,
                () -> monthlyTableQuery.monthliesFacets(readKey, q, facetCol, facetKw, limit));
    }

    public List<PayrollMonthlyPeriodView> monthlyPeriods(long baseId) {
        return PayrollZoneHolder.callBase(baseId, monthlyQueryService::periodOptions);
    }

    public PayrollMonthlyDetailView monthlyDetail(long baseId, Long id) {
        return PayrollZoneHolder.callBase(baseId, () -> monthlyQueryService.monthlyDetail(id));
    }

    public List<PayrollMonthlyGridRowView> monthlyGrid(String readKey, long baseId, Long groupId,
            Integer year, Integer month, PayrollTableQueryParams q) {
        return PayrollZoneHolder.callBase(baseId, () -> monthlyTableQuery.monthlyGrid(readKey,
                groupId, year, month, q.colFilters(), q.sortKey(), q.sortDir()));
    }

    public TableFacetResult monthlyGridFacets(String readKey, long baseId, Long groupId, Integer year,
            Integer month, PayrollTableQueryParams q, String facetCol, String facetKw, Integer limit) {
        return PayrollZoneHolder.callBase(baseId, () -> monthlyTableQuery.monthlyGridFacets(readKey,
                groupId, year, month, q.colFilters(), facetCol, facetKw, limit));
    }

    public List<PayrollMonthlyEditLogRowView> monthlyEditLogs(long baseId, Long monthlyId, Long itemId) {
        return PayrollZoneHolder.callBase(baseId, () -> monthlyGridQueryService.monthlyEditLogs(monthlyId, itemId));
    }

    public PayrollMonthlyStatsView monthlyStats(long baseId, Long groupId, Integer year, Integer month) {
        return PayrollZoneHolder.callBase(baseId, () -> monthlyQueryService.monthStatistics(groupId, year, month));
    }

    public PageView<PayrollOpLogRowView> opLogs(String readKey, long baseId,
            PayrollTableQueryParams q, long page, long size) {
        return PayrollZoneHolder.callBase(baseId, () -> configTableQuery.opLogs(readKey,
                q.module(), q.colFilters(), q.sortKey(), q.sortDir(), page, size));
    }

    public TableFacetResult opLogsFacets(String readKey, long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return PayrollZoneHolder.callBase(baseId, () -> configTableQuery.opLogsFacets(readKey,
                q.module(), q.colFilters(), facetCol, facetKw, limit));
    }

    public List<BasePerfRuleView> perfRules(String readKey, long baseId, PayrollTableQueryParams q) {
        return PayrollZoneHolder.callBase(baseId, () -> baseTableQuery.perfRules(readKey, baseId,
                q.keyword(), q.colFilters(), q.sortKey(), q.sortDir()));
    }

    public TableFacetResult perfRulesFacets(String readKey, long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return PayrollZoneHolder.callBase(baseId, () -> baseTableQuery.perfRulesFacets(readKey, baseId,
                q.keyword(), q.colFilters(), facetCol, facetKw, limit));
    }

    public List<BasePerfRuleLogView> perfRuleLogs(long baseId, Long pricingDetailId) {
        return PayrollZoneHolder.callBase(baseId, () -> perfRuleQueryService.listLogs(baseId, pricingDetailId));
    }

    public BasePayrollPerfSnapshotView perfSnapshot(long baseId, Long groupId, Integer year, Integer month) {
        return PayrollZoneHolder.callBase(baseId,
                () -> perfSnapshotService.getSnapshotView(baseId, groupId, year, month));
    }

    public PageView<PayrollSlipBatchRowView> slipBatches(String readKey, long baseId,
            PayrollTableQueryParams q, long page, long size) {
        return PayrollZoneHolder.callBase(baseId, () -> configTableQuery.slipBatches(readKey,
                q.year(), q.month(), q.status(), q.colFilters(), q.sortKey(), q.sortDir(), page, size));
    }

    public TableFacetResult slipBatchesFacets(String readKey, long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return PayrollZoneHolder.callBase(baseId, () -> configTableQuery.slipBatchesFacets(readKey,
                q.year(), q.month(), q.status(), q.colFilters(), facetCol, facetKw, limit));
    }

    public PayrollSlipBatchReadResult.BatchDetailView slipBatchDetail(long baseId, Long batchId) {
        return PayrollZoneHolder.callBase(baseId, () -> slipQueryService.batchDetail(batchId));
    }

    public List<BasePayrollBatchCandidateView> slipCandidates(long baseId, int year, int month, Long groupId) {
        return PayrollZoneHolder.callBase(baseId,
                () -> baseBatchQueryService.slipCandidates(year, month, groupId));
    }

    public List<PayrollSlipFeedbacksReadResult.FeedbackRow> slipFeedbacks(long baseId, String year,
            String employeeId, String handled) {
        return PayrollZoneHolder.callBase(baseId,
                () -> slipQueryService.feedbacks(year, employeeId, handled));
    }

    public List<PayrollSlipStatsReadResult.MonthStatRow> slipStats(long baseId, String year) {
        return PayrollZoneHolder.callBase(baseId, () -> slipQueryService.stats(year));
    }

    public PageView<PayrollPayBatchRowView> payBatches(String readKey, long baseId,
            PayrollTableQueryParams q, long page, long size) {
        return PayrollZoneHolder.callBase(baseId, () -> configTableQuery.payBatches(readKey,
                q.year(), q.month(), q.status(), q.colFilters(), q.sortKey(), q.sortDir(), page, size));
    }

    public TableFacetResult payBatchesFacets(String readKey, long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return PayrollZoneHolder.callBase(baseId, () -> configTableQuery.payBatchesFacets(readKey,
                q.year(), q.month(), q.status(), q.colFilters(), facetCol, facetKw, limit));
    }

    public PayrollPayBatchReadResult.BatchDetailView payBatchDetail(long baseId, Long batchId) {
        return PayrollZoneHolder.callBase(baseId, () -> payQueryService.batchDetail(batchId));
    }

    public List<BasePayrollBatchCandidateView> payCandidates(long baseId, int year, int month, Long groupId) {
        return PayrollZoneHolder.callBase(baseId,
                () -> baseBatchQueryService.payCandidates(year, month, groupId));
    }

    /** 经营台账薪酬汇总（仅考勤组封账与发放批聚合人数及总额，严禁含逐人字段） */
    public BasePayrollLedgerAggView ledgerSummary(Set<Long> baseIds, Integer year, Integer month) {
        return ledgerQuerySupport.summarize(baseIds, year, month);
    }
}
