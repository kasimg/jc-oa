package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.dto.BasePayrollBatchCandidateView;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchReadResult;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchRowView;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchRowView;
import com.jc.oa.hros.payroll.dto.PayrollSlipFeedbacksReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSlipStatsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.service.PayrollBaseOperatingQuery;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营-电子工资条批与工资发放批读服务 (ticket 09):
 * - 工资条批与发放候选人仅开放给 baseoperating.payroll (核算);
 * - 工资发放批分页与详情开放给 baseoperating.payroll 与 baseoperating.payconfirm (出纳);
 * - baseoperating.view 严禁访问。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseOperatingPayrollBatchQueryService {

    private final BaseAccessScopeService accessScope;
    private final PayrollBaseOperatingQuery payrollQuery;

    public PageView<PayrollSlipBatchRowView> slipBatches(Long baseId, PayrollTableQueryParams q,
            long page, long size) {
        return payrollQuery.slipBatches(BaseOperatingConstants.READ_KEY_PAYROLL_SLIP_BATCHES,
                requirePayrollBase(baseId), q, page, size);
    }

    public TableFacetResult slipBatchesFacets(Long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return payrollQuery.slipBatchesFacets(BaseOperatingConstants.READ_KEY_PAYROLL_SLIP_BATCHES,
                requirePayrollBase(baseId), q, facetCol, facetKw, limit);
    }

    public PayrollSlipBatchReadResult.BatchDetailView slipBatchDetail(Long baseId, String id) {
        return payrollQuery.slipBatchDetail(requirePayrollBase(baseId), OrgIdUtils.parseOrNull(id));
    }

    public List<BasePayrollBatchCandidateView> slipCandidates(Long baseId, int year, int month, String groupId) {
        return payrollQuery.slipCandidates(requirePayrollBase(baseId), year, month, OrgIdUtils.parseOrNull(groupId));
    }

    public List<PayrollSlipFeedbacksReadResult.FeedbackRow> slipFeedbacks(Long baseId, String year,
            String employeeId, String handled) {
        return payrollQuery.slipFeedbacks(requirePayrollBase(baseId), year, employeeId, handled);
    }

    public List<PayrollSlipStatsReadResult.MonthStatRow> slipStats(Long baseId, String year) {
        return payrollQuery.slipStats(requirePayrollBase(baseId), year);
    }

    public PageView<PayrollPayBatchRowView> payBatches(Long baseId, PayrollTableQueryParams q,
            long page, long size) {
        return payrollQuery.payBatches(BaseOperatingConstants.READ_KEY_PAYROLL_PAY_BATCHES,
                requirePayBatchReadBase(baseId), q, page, size);
    }

    public TableFacetResult payBatchesFacets(Long baseId, PayrollTableQueryParams q,
            String facetCol, String facetKw, Integer limit) {
        return payrollQuery.payBatchesFacets(BaseOperatingConstants.READ_KEY_PAYROLL_PAY_BATCHES,
                requirePayBatchReadBase(baseId), q, facetCol, facetKw, limit);
    }

    public PayrollPayBatchReadResult.BatchDetailView payBatchDetail(Long baseId, String id) {
        return payrollQuery.payBatchDetail(requirePayBatchReadBase(baseId), OrgIdUtils.parseOrNull(id));
    }

    public List<BasePayrollBatchCandidateView> payCandidates(Long baseId, int year, int month, String groupId) {
        return payrollQuery.payCandidates(requirePayrollBase(baseId), year, month, OrgIdUtils.parseOrNull(groupId));
    }

    private long requirePayrollBase(Long baseId) {
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_PAYROLL);
        return accessScope.requireBaseAccess(baseId);
    }

    private long requirePayBatchReadBase(Long baseId) {
        accessScope.requireAnyPoint(
                BaseOperatingConstants.POINT_PAYROLL,
                BaseOperatingConstants.POINT_PAYCONFIRM);
        return accessScope.requireBaseAccess(baseId);
    }
}
