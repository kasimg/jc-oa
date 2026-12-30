package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollPeriodRequest;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.dto.BasePerfRuleDeleteRequest;
import com.jc.oa.hros.payroll.dto.BasePerfRuleSaveRequest;
import com.jc.oa.hros.payroll.dto.BasePerfRuleView;
import com.jc.oa.hros.payroll.dto.PayrollArchiveCellSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollArchiveSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollBaseImportResult;
import com.jc.oa.hros.payroll.dto.PayrollBaseImportTemplateView;
import com.jc.oa.hros.payroll.dto.PayrollGroupDetailView;
import com.jc.oa.hros.payroll.dto.PayrollGroupSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollItemSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollItemView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyBatchView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyCancelRequest;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyDetailView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyEditValueRequest;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyExportView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyPeriodRequest;
import com.jc.oa.hros.payroll.dto.PayrollTemplateSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollTemplateView;
import com.jc.oa.hros.payroll.service.PayrollBaseOperatingWriteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 基地经营-基地薪酬写服务 (ticket 07):
 * 全部入口强制校验 baseoperating.payroll + BaseAccessScopeService.requireBaseAccess(baseId),
 * 服务端注入 (zone=2, base_id) 上下文并委托 PayrollBaseOperatingWriteService 执行。
 */
@Service
@RequiredArgsConstructor
public class BaseOperatingPayrollWriteService {

    private final BaseAccessScopeService accessScope;
    private final PayrollBaseOperatingWriteService payrollWrite;

    @Transactional
    public PayrollItemView saveItem(Long baseId, PayrollItemSaveRequest req) {
        return payrollWrite.saveItem(requirePayrollBase(baseId), req);
    }

    @Transactional
    public PayrollItemView toggleItem(Long baseId, PayrollIdRequest req) {
        return payrollWrite.toggleItem(requirePayrollBase(baseId), req);
    }

    @Transactional
    public void deleteItem(Long baseId, PayrollIdRequest req) {
        payrollWrite.deleteItem(requirePayrollBase(baseId), req);
    }

    @Transactional
    public PayrollTemplateView saveTemplate(Long baseId, PayrollTemplateSaveRequest req) {
        return payrollWrite.saveTemplate(requirePayrollBase(baseId), req);
    }

    @Transactional
    public void deleteTemplate(Long baseId, PayrollIdRequest req) {
        payrollWrite.deleteTemplate(requirePayrollBase(baseId), req);
    }

    @Transactional
    public PayrollGroupDetailView saveGroup(Long baseId, PayrollGroupSaveRequest req) {
        return payrollWrite.saveGroup(requirePayrollBase(baseId), req);
    }

    @Transactional
    public Long saveArchive(Long baseId, PayrollArchiveSaveRequest req) {
        return payrollWrite.saveArchive(requirePayrollBase(baseId), req);
    }

    @Transactional
    public void saveArchiveCell(Long baseId, PayrollArchiveCellSaveRequest req) {
        payrollWrite.saveArchiveCell(requirePayrollBase(baseId), req);
    }

    @Transactional
    public void deleteArchive(Long baseId, PayrollIdRequest req) {
        payrollWrite.deleteArchive(requirePayrollBase(baseId), req);
    }

    @Transactional(readOnly = true)
    public PayrollBaseImportTemplateView archiveImportTemplate(Long baseId) {
        return payrollWrite.archiveImportTemplate(requirePayrollBase(baseId));
    }

    @Transactional
    public PayrollBaseImportResult importArchives(Long baseId, String enableDate, MultipartFile file) {
        return payrollWrite.importArchives(requirePayrollBase(baseId), enableDate, file);
    }

    @Transactional
    public PayrollMonthlyBatchView calculateMonthlies(Long baseId, PayrollMonthlyPeriodRequest req) {
        return payrollWrite.calculateMonthlies(requirePayrollBase(baseId), req);
    }

    @Transactional
    public PayrollMonthlyBatchView confirmMonthlies(Long baseId, PayrollMonthlyPeriodRequest req) {
        return payrollWrite.confirmMonthlies(requirePayrollBase(baseId), req);
    }

    @Transactional
    public PayrollMonthlyBatchView cancelConfirmMonthlies(Long baseId, PayrollMonthlyCancelRequest req) {
        return payrollWrite.cancelConfirmMonthlies(requirePayrollBase(baseId), req);
    }

    @Transactional
    public PayrollMonthlyDetailView editMonthlyValue(Long baseId, PayrollMonthlyEditValueRequest req) {
        return payrollWrite.editMonthlyValue(requirePayrollBase(baseId), req);
    }

    @Transactional(readOnly = true)
    public PayrollBaseImportTemplateView monthlyImportTemplate(Long queryBaseId,
            BaseOperatingPayrollPeriodRequest req) {
        long verified = requireSinglePayrollBase(queryBaseId, req.baseId());
        return payrollWrite.monthlyImportTemplate(verified, OrgIdUtils.parseOrNull(req.groupId()),
                req.year(), req.month());
    }

    @Transactional
    public PayrollBaseImportResult importMonthlyValues(Long baseId, String groupId, int year, int month,
            MultipartFile file) {
        return payrollWrite.importMonthlyValues(requirePayrollBase(baseId),
                OrgIdUtils.parseOrNull(groupId), year, month, file);
    }

    @Transactional(readOnly = true)
    public PayrollMonthlyExportView exportMonthlies(Long baseId, PayrollMonthlyPeriodRequest req) {
        return payrollWrite.exportMonthlies(requirePayrollBase(baseId),
                OrgIdUtils.parseOrNull(req.groupId()), req.year(), req.month());
    }

    @Transactional
    public BasePerfRuleView savePerfRule(Long baseId, BasePerfRuleSaveRequest req) {
        return payrollWrite.savePerfRule(requirePayrollBase(baseId), req);
    }

    @Transactional
    public void deletePerfRule(Long baseId, BasePerfRuleDeleteRequest req) {
        payrollWrite.deletePerfRule(requirePayrollBase(baseId), req);
    }

    @Transactional(readOnly = true)
    public PayrollMonthlyExportView exportPerfReconcile(Long baseId, PayrollMonthlyPeriodRequest req) {
        return payrollWrite.exportPerfReconcile(requirePayrollBase(baseId),
                OrgIdUtils.parseOrNull(req.groupId()), req.year(), req.month());
    }

    private long requirePayrollBase(Long baseId) {
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_PAYROLL);
        return accessScope.requireBaseAccess(baseId);
    }

    private long requireSinglePayrollBase(Long queryBaseId, Long bodyBaseId) {
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_PAYROLL);
        return accessScope.requireSingleBaseAccess(queryBaseId, bodyBaseId);
    }
}
