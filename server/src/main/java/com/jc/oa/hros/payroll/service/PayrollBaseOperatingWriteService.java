package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.dto.BasePayrollConfirmPayRequest;
import com.jc.oa.hros.payroll.dto.BasePayrollPayBatchCreateRequest;
import com.jc.oa.hros.payroll.dto.BasePayrollSlipBatchCreateRequest;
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
import com.jc.oa.hros.payroll.dto.PayrollPayBatchExportView;
import com.jc.oa.hros.payroll.dto.PayrollTemplateSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollTemplateView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 基地薪酬写门面 (V463 ticket 07):
 * 1) 供 base 域开启「启用基地经营核算」时初始化标准薪资项与默认模板 (ensureBaseInitialized);
 * 2) 供 baseoperating 域经权限与基地访问范围鉴权后委托调用, 注入 (zone=2, base_id) 上下文。
 */
@Service
@RequiredArgsConstructor
public class PayrollBaseOperatingWriteService {

    private final PayrollBaseOperatingInitWriteService initService;
    private final PayrollBaseOperatingArchiveImportWriteService archiveImportService;
    private final PayrollBaseOperatingMonthlyImportWriteService monthlyImportService;
    private final PayrollItemWriteService itemWriteService;
    private final PayrollTemplateWriteService templateWriteService;
    private final PayrollGroupWriteService groupWriteService;
    private final PayrollArchiveWriteService archiveWriteService;
    private final PayrollMonthlyCalculateWriteService calculateWriteService;
    private final PayrollMonthlyWriteService monthlyWriteService;
    private final PayrollMonthlyValueWriteService valueWriteService;
    private final PayrollMonthlyExportService exportService;
    private final BasePerfRuleWriteService perfRuleWriteService;
    private final BasePayrollPerfSnapshotQueryService perfSnapshotService;
    private final PayrollSlipWriteService slipWriteService;
    private final PayrollPayWriteService payWriteService;
    private final PayrollPayQueryService payQueryService;
    private final PayrollBaseBatchWriteService baseBatchWriteService;

    /** 首次启用基地经营核算时幂等初始化标准薪资项与默认模板 (绝不复制或引用总部定薪) */
    @Transactional
    public void ensureBaseInitialized(long baseId) {
        initService.ensureBaseInitialized(baseId);
    }

    @Transactional
    public PayrollItemView saveItem(long baseId, PayrollItemSaveRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> itemWriteService.save(req));
    }

    @Transactional
    public PayrollItemView toggleItem(long baseId, PayrollIdRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> itemWriteService.toggle(req));
    }

    @Transactional
    public void deleteItem(long baseId, PayrollIdRequest req) {
        PayrollZoneHolder.callBase(baseId, () -> {
            itemWriteService.delete(req);
            return null;
        });
    }

    @Transactional
    public PayrollTemplateView saveTemplate(long baseId, PayrollTemplateSaveRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> templateWriteService.save(req));
    }

    @Transactional
    public void deleteTemplate(long baseId, PayrollIdRequest req) {
        PayrollZoneHolder.callBase(baseId, () -> {
            templateWriteService.delete(req);
            return null;
        });
    }

    @Transactional
    public PayrollGroupDetailView saveGroup(long baseId, PayrollGroupSaveRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> groupWriteService.save(req));
    }

    @Transactional
    public Long saveArchive(long baseId, PayrollArchiveSaveRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> archiveWriteService.save(req));
    }

    @Transactional
    public void saveArchiveCell(long baseId, PayrollArchiveCellSaveRequest req) {
        PayrollZoneHolder.callBase(baseId, () -> {
            archiveWriteService.saveCell(req);
            return null;
        });
    }

    @Transactional
    public void deleteArchive(long baseId, PayrollIdRequest req) {
        PayrollZoneHolder.callBase(baseId, () -> {
            archiveWriteService.delete(req);
            return null;
        });
    }

    @Transactional(readOnly = true)
    public PayrollBaseImportTemplateView archiveImportTemplate(long baseId) {
        return archiveImportService.archiveImportTemplate(baseId);
    }

    @Transactional
    public PayrollBaseImportResult importArchives(long baseId, String enableDate, MultipartFile file) {
        return archiveImportService.importArchives(baseId, enableDate, file);
    }

    @Transactional
    public PayrollMonthlyBatchView calculateMonthlies(long baseId, PayrollMonthlyPeriodRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> calculateWriteService.calculate(req));
    }

    @Transactional
    public PayrollMonthlyBatchView confirmMonthlies(long baseId, PayrollMonthlyPeriodRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> monthlyWriteService.confirm(req));
    }

    @Transactional
    public PayrollMonthlyBatchView cancelConfirmMonthlies(long baseId, PayrollMonthlyCancelRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> monthlyWriteService.cancelConfirm(req));
    }

    @Transactional
    public PayrollMonthlyDetailView editMonthlyValue(long baseId, PayrollMonthlyEditValueRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> valueWriteService.editValue(req));
    }

    @Transactional(readOnly = true)
    public PayrollBaseImportTemplateView monthlyImportTemplate(long baseId, Long groupId, int year, int month) {
        return monthlyImportService.monthlyImportTemplate(baseId, groupId, year, month);
    }

    @Transactional
    public PayrollBaseImportResult importMonthlyValues(long baseId, Long groupId, int year, int month,
            MultipartFile file) {
        return monthlyImportService.importMonthlyValues(baseId, groupId, year, month, file);
    }

    @Transactional(readOnly = true)
    public PayrollMonthlyExportView exportMonthlies(long baseId, Long groupId, Integer year, Integer month) {
        return PayrollZoneHolder.callBase(baseId, () -> exportService.exportExcel(groupId, year, month));
    }

    @Transactional
    public BasePerfRuleView savePerfRule(long baseId, BasePerfRuleSaveRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> perfRuleWriteService.save(baseId, req));
    }

    @Transactional
    public void deletePerfRule(long baseId, BasePerfRuleDeleteRequest req) {
        PayrollZoneHolder.callBase(baseId, () -> {
            perfRuleWriteService.delete(baseId, req);
            return null;
        });
    }

    @Transactional(readOnly = true)
    public PayrollMonthlyExportView exportPerfReconcile(long baseId, Long groupId, Integer year, Integer month) {
        return PayrollZoneHolder.callBase(baseId,
                () -> perfSnapshotService.exportReconcile(baseId, groupId, year, month));
    }

    @Transactional
    public Long createSlipBatch(long baseId, BasePayrollSlipBatchCreateRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> baseBatchWriteService.createSlipBatch(req));
    }

    @Transactional
    public int sendSlipBatch(long baseId, String id) {
        return PayrollZoneHolder.callBase(baseId, () -> slipWriteService.send(new PayrollIdRequest(id)));
    }

    @Transactional
    public void deleteSlipBatch(long baseId, String id) {
        PayrollZoneHolder.callBase(baseId, () -> {
            slipWriteService.delete(new PayrollIdRequest(id));
            return null;
        });
    }

    @Transactional
    public void handleSlipFeedback(long baseId, String id) {
        PayrollZoneHolder.callBase(baseId, () -> {
            slipWriteService.handleFeedback(new PayrollIdRequest(id));
            return null;
        });
    }

    @Transactional
    public Long createPayBatch(long baseId, BasePayrollPayBatchCreateRequest req) {
        return PayrollZoneHolder.callBase(baseId, () -> baseBatchWriteService.createPayBatch(req));
    }

    @Transactional
    public void deletePayBatch(long baseId, String id) {
        PayrollZoneHolder.callBase(baseId, () -> {
            payWriteService.delete(new PayrollIdRequest(id));
            return null;
        });
    }

    @Transactional(readOnly = true)
    public PayrollPayBatchExportView exportPayBatchBankCsv(long baseId, Long batchId) {
        return PayrollZoneHolder.callBase(baseId, () -> payQueryService.exportBankCsv(batchId));
    }

    @Transactional
    public void confirmPay(long baseId, BasePayrollConfirmPayRequest req) {
        PayrollZoneHolder.callBase(baseId, () -> {
            baseBatchWriteService.confirmPay(req);
            return null;
        });
    }
}
