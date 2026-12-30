package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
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
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.dto.PayrollTemplateView;
import com.jc.oa.hros.payroll.service.PayrollArchiveGridQueryService;
import com.jc.oa.hros.payroll.service.PayrollBaseOperatingQuery;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营-基地薪酬读查询服务 (ticket 07):
 * 统一校验 baseoperating.payroll 功能点与单基地访问范围 (requireBaseAccess),
 * 经 PayrollBaseOperatingQuery 注入 (zone=2, base_id) 上下文查数。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseOperatingPayrollQueryService {

    private final BaseAccessScopeService accessScope;
    private final PayrollBaseOperatingQuery payrollQuery;

    public List<PayrollItemView> items(Long baseId, PayrollTableQueryParams q) {
        return payrollQuery.items(BaseOperatingConstants.READ_KEY_PAYROLL_ITEMS,
                requirePayrollBase(baseId), q);
    }

    public TableFacetResult itemsFacets(Long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return payrollQuery.itemsFacets(BaseOperatingConstants.READ_KEY_PAYROLL_ITEMS,
                requirePayrollBase(baseId), q, facetCol, facetKw, limit);
    }

    public PageView<PayrollTemplateView> templates(Long baseId, PayrollTableQueryParams q,
            long page, long size) {
        return payrollQuery.templates(BaseOperatingConstants.READ_KEY_PAYROLL_TEMPLATES,
                requirePayrollBase(baseId), q, page, size);
    }

    public TableFacetResult templatesFacets(Long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return payrollQuery.templatesFacets(BaseOperatingConstants.READ_KEY_PAYROLL_TEMPLATES,
                requirePayrollBase(baseId), q, facetCol, facetKw, limit);
    }

    public List<PayrollTemplateView> templateOptions(Long baseId) {
        return payrollQuery.templateOptions(requirePayrollBase(baseId));
    }

    public PayrollTemplateView templateDetail(Long baseId, String id) {
        return payrollQuery.templateDetail(requirePayrollBase(baseId), OrgIdUtils.parseOrNull(id));
    }

    public List<PayrollGroupOptionView> groupOptions(Long baseId) {
        return payrollQuery.groupOptions(requirePayrollBase(baseId));
    }

    public List<PayrollBaseAttGroupOptionView> attGroupOptions(Long baseId) {
        return payrollQuery.attGroupOptions(requirePayrollBase(baseId));
    }

    public PayrollGroupDetailView groupDetail(Long baseId, String id, String attendanceGroupId) {
        return payrollQuery.groupDetail(requirePayrollBase(baseId),
                OrgIdUtils.parseOrNull(id), OrgIdUtils.parseOrNull(attendanceGroupId));
    }

    public PageView<PayrollBaseRosterArchiveView> archives(Long baseId, PayrollTableQueryParams q,
            long page, long size) {
        return payrollQuery.rosterArchives(BaseOperatingConstants.READ_KEY_PAYROLL_ARCHIVES,
                requirePayrollBase(baseId), q, page, size);
    }

    public TableFacetResult archivesFacets(Long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return payrollQuery.rosterArchivesFacets(BaseOperatingConstants.READ_KEY_PAYROLL_ARCHIVES,
                requirePayrollBase(baseId), q, facetCol, facetKw, limit);
    }

    public PayrollArchiveGridQueryService.GridPage archiveGrid(Long baseId, String groupId,
            Integer year, Integer month, PayrollTableQueryParams q, long page, long size) {
        return payrollQuery.archiveGrid(BaseOperatingConstants.READ_KEY_PAYROLL_ARCHIVE_GRID,
                requirePayrollBase(baseId), OrgIdUtils.parseOrNull(groupId), year, month, q, page, size);
    }

    public TableFacetResult archiveGridFacets(Long baseId, String groupId, Integer year, Integer month,
            PayrollTableQueryParams q, String facetCol, String facetKw, Integer limit) {
        return payrollQuery.archiveGridFacets(BaseOperatingConstants.READ_KEY_PAYROLL_ARCHIVE_GRID,
                requirePayrollBase(baseId), OrgIdUtils.parseOrNull(groupId), year, month, q,
                facetCol, facetKw, limit);
    }

    public PayrollArchiveReadResult.ArchiveDetailView archiveDetail(Long baseId, String employeeId) {
        return payrollQuery.archiveDetail(requirePayrollBase(baseId), OrgIdUtils.parseOrNull(employeeId));
    }

    public PageView<PayrollMonthlyRowView> monthlies(Long baseId, PayrollTableQueryParams q,
            long page, long size) {
        return payrollQuery.monthlies(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLIES,
                requirePayrollBase(baseId), q, page, size);
    }

    public TableFacetResult monthliesFacets(Long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return payrollQuery.monthliesFacets(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLIES,
                requirePayrollBase(baseId), q, facetCol, facetKw, limit);
    }

    public List<PayrollMonthlyPeriodView> monthlyPeriods(Long baseId) {
        return payrollQuery.monthlyPeriods(requirePayrollBase(baseId));
    }

    public PayrollMonthlyDetailView monthlyDetail(Long baseId, String id) {
        return payrollQuery.monthlyDetail(requirePayrollBase(baseId), OrgIdUtils.parseOrNull(id));
    }

    public List<PayrollMonthlyGridRowView> monthlyGrid(Long baseId, String groupId, Integer year,
            Integer month, PayrollTableQueryParams q) {
        return payrollQuery.monthlyGrid(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLY_GRID,
                requirePayrollBase(baseId), OrgIdUtils.parseOrNull(groupId), year, month, q);
    }

    public TableFacetResult monthlyGridFacets(Long baseId, String groupId, Integer year, Integer month,
            PayrollTableQueryParams q, String facetCol, String facetKw, Integer limit) {
        return payrollQuery.monthlyGridFacets(BaseOperatingConstants.READ_KEY_PAYROLL_MONTHLY_GRID,
                requirePayrollBase(baseId), OrgIdUtils.parseOrNull(groupId), year, month, q,
                facetCol, facetKw, limit);
    }

    public List<PayrollMonthlyEditLogRowView> monthlyEditLogs(Long baseId, String monthlyId, String itemId) {
        return payrollQuery.monthlyEditLogs(requirePayrollBase(baseId),
                OrgIdUtils.parseOrNull(monthlyId), OrgIdUtils.parseOrNull(itemId));
    }

    public PayrollMonthlyStatsView monthlyStats(Long baseId, String groupId, Integer year, Integer month) {
        return payrollQuery.monthlyStats(requirePayrollBase(baseId), OrgIdUtils.parseOrNull(groupId), year, month);
    }

    public PageView<PayrollOpLogRowView> opLogs(Long baseId, PayrollTableQueryParams q, long page, long size) {
        return payrollQuery.opLogs(BaseOperatingConstants.READ_KEY_PAYROLL_OP_LOGS,
                requirePayrollBase(baseId), q, page, size);
    }

    public TableFacetResult opLogsFacets(Long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return payrollQuery.opLogsFacets(BaseOperatingConstants.READ_KEY_PAYROLL_OP_LOGS,
                requirePayrollBase(baseId), q, facetCol, facetKw, limit);
    }

    public List<BasePerfRuleView> perfRules(Long baseId, PayrollTableQueryParams q) {
        return payrollQuery.perfRules(BaseOperatingConstants.READ_KEY_PAYROLL_PERF_RULES,
                requirePayrollBase(baseId), q);
    }

    public TableFacetResult perfRulesFacets(Long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return payrollQuery.perfRulesFacets(BaseOperatingConstants.READ_KEY_PAYROLL_PERF_RULES,
                requirePayrollBase(baseId), q, facetCol, facetKw, limit);
    }

    public List<BasePerfRuleLogView> perfRuleLogs(Long baseId, String pricingDetailId) {
        return payrollQuery.perfRuleLogs(requirePayrollBase(baseId), OrgIdUtils.parseOrNull(pricingDetailId));
    }

    public BasePayrollPerfSnapshotView perfSnapshot(Long baseId, String groupId, Integer year, Integer month) {
        return payrollQuery.perfSnapshot(requirePayrollBase(baseId), OrgIdUtils.parseOrNull(groupId), year, month);
    }

    private long requirePayrollBase(Long baseId) {
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_PAYROLL);
        return accessScope.requireBaseAccess(baseId);
    }
}
