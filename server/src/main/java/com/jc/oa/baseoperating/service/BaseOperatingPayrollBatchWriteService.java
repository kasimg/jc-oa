package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.dto.BasePayrollBatchIdRequest;
import com.jc.oa.hros.payroll.dto.BasePayrollConfirmPayRequest;
import com.jc.oa.hros.payroll.dto.BasePayrollPayBatchCreateRequest;
import com.jc.oa.hros.payroll.dto.BasePayrollSlipBatchCreateRequest;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchExportView;
import com.jc.oa.hros.payroll.service.PayrollBaseOperatingWriteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营-电子工资条批与工资发放批写服务 (ticket 09):
 * 严格落实 baseoperating.payroll (核算) 与 baseoperating.payconfirm (出纳) 拆权隔离。
 */
@Service
@RequiredArgsConstructor
public class BaseOperatingPayrollBatchWriteService {

    private final BaseAccessScopeService accessScope;
    private final PayrollBaseOperatingWriteService payrollWrite;

    @Transactional
    public Long createSlipBatch(Long queryBaseId, BasePayrollSlipBatchCreateRequest req) {
        long verified = requirePayrollBase(queryBaseId, req.baseId());
        return payrollWrite.createSlipBatch(verified, req);
    }

    @Transactional
    public int sendSlipBatch(Long queryBaseId, BasePayrollBatchIdRequest req) {
        long verified = requirePayrollBase(queryBaseId, req.baseId());
        return payrollWrite.sendSlipBatch(verified, req.id());
    }

    @Transactional
    public void deleteSlipBatch(Long queryBaseId, BasePayrollBatchIdRequest req) {
        long verified = requirePayrollBase(queryBaseId, req.baseId());
        payrollWrite.deleteSlipBatch(verified, req.id());
    }

    @Transactional
    public void handleSlipFeedback(Long queryBaseId, BasePayrollBatchIdRequest req) {
        long verified = requirePayrollBase(queryBaseId, req.baseId());
        payrollWrite.handleSlipFeedback(verified, req.id());
    }

    @Transactional
    public Long createPayBatch(Long queryBaseId, BasePayrollPayBatchCreateRequest req) {
        long verified = requirePayrollBase(queryBaseId, req.baseId());
        return payrollWrite.createPayBatch(verified, req);
    }

    @Transactional
    public void deletePayBatch(Long queryBaseId, BasePayrollBatchIdRequest req) {
        long verified = requirePayrollBase(queryBaseId, req.baseId());
        payrollWrite.deletePayBatch(verified, req.id());
    }

    @Transactional(readOnly = true)
    public PayrollPayBatchExportView exportPayBatchBankCsv(Long queryBaseId, BasePayrollBatchIdRequest req) {
        accessScope.requireAnyPoint(
                BaseOperatingConstants.POINT_PAYROLL,
                BaseOperatingConstants.POINT_PAYCONFIRM);
        long verified = accessScope.requireSingleBaseAccess(queryBaseId, req.baseId());
        return payrollWrite.exportPayBatchBankCsv(verified, OrgIdUtils.parseOrNull(req.id()));
    }

    @Transactional
    public void confirmPay(Long queryBaseId, BasePayrollConfirmPayRequest req) {
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_PAYCONFIRM);
        long verified = accessScope.requireSingleBaseAccess(queryBaseId, req.baseId());
        payrollWrite.confirmPay(verified, req);
    }

    private long requirePayrollBase(Long queryBaseId, Long bodyBaseId) {
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_PAYROLL);
        return accessScope.requireSingleBaseAccess(queryBaseId, bodyBaseId);
    }
}
