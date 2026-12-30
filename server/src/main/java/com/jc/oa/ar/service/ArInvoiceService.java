package com.jc.oa.ar.service;

import com.jc.oa.ar.dto.ArInvoiceFormInput;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.dto.ArInvoiceLaunchRequest;
import com.jc.oa.ar.dto.ArInvoiceLaunchView;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.entity.FinInvoiceSettleLinkEntity;
import com.jc.oa.ar.entity.FinReceivableEntity;
import com.jc.oa.ar.enums.ArLogAction;
import com.jc.oa.ar.factory.ArFactory;
import com.jc.oa.ar.mapper.FinInvoiceLogMapper;
import com.jc.oa.ar.mapper.FinInvoiceMapper;
import com.jc.oa.ar.mapper.FinInvoiceSettleLinkMapper;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.ar.mapper.FinReceivableMapper;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.enums.ProjectCustomerLockTypeEnum;
import com.jc.oa.project.service.ProjectCrossWriteService;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.reconcile.service.ReconcileDiffRecheckWriteService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 开票并生成待收款动作面 (ticket 04): 按核对后的真实票号/票面开票日期/开票主体/票面金额登记
 * 销项发票 → 生成同额应收单 (沿用项目归属) → 可同时关联本项目多期客户结算期 → 登记原始凭证与
 * OCR 原值/确认值/差异 → 项目已对账→已开票。全链 @Transactional 原子; 任一步失败整体回滚。
 */
@Service
@RequiredArgsConstructor
public class ArInvoiceService {

    private final FinInvoiceMapper invoiceMapper;
    private final FinInvoiceLogMapper invoiceLogMapper;
    private final FinReceivableMapper receivableMapper;
    private final FinInvoiceSettleLinkMapper linkMapper;
    private final ArProjectAdvancer projectAdvance;
    private final ArLogWriter logs;
    private final ArQueryService queryService;
    private final ArFactory factory;
    private final ArInvoiceValidator validator;
    private final ArInvoiceLinkValidator linkValidator;
    private final ArInvoiceTrailWriter trailWriter;
    private final ReconcileDiffRecheckWriteService reconcileSync;
    private final ArRefMapper refMapper;
    private final ProjectCrossWriteService projectWindow;

    /** /invoice-launch: 发票+应收+可选结算关联+原始凭证留痕, 返回 {inv, ar} 两行 */
    @Transactional
    public ArInvoiceLaunchView launch(ArInvoiceLaunchRequest req) {
        recordLaunchFacts(req == null ? null : req.proj());
        ArInvoiceFormInput.Launch input = validator.validateLaunch(req);
        List<ArInvoiceLinkValidator.LinkInput> links = req.settleIds() == null || req.settleIds().isEmpty()
                ? List.of()
                : linkValidator.validateForSales(input.fields().target().projectId(),
                        input.fields().target().customerId(), req.settleIds());
        FinInvoiceEntity inv = factory.invoice(input);
        DupKeyGuard.guard(() -> invoiceMapper.insert(inv), ArErrorCode.DUP_UKS);
        invoiceLogMapper.insert(factory.invoiceLog(inv, input));
        FinReceivableEntity ar = factory.receivableFromInvoice(input, inv);
        receivableMapper.insert(ar);
        logs.add(ar.getId(), ArLogAction.INVOICE);
        trailWriter.recordReceivableCreated(ar, input.fields().target().projCode(),
                input.fields().target().projectName(), input.fields().issuedOn());
        insertLinks(inv.getId(), links);
        trailWriter.recordSource(inv, input.fields(), input.attachment(), input.ocrRaw(), input.confirmed());
        projectAdvance.advanceToInvoiced(input.fields().target().projCode());
        reconcileSync.recheckInvoice(inv.getId());
        return new ArInvoiceLaunchView(queryService.invoiceRowOf(inv.getId()), queryService.rowOf(ar.getId()));
    }

    /** 开票/应收事实: 锁项目行并幂等记永久锁定 (校验前落事实, 同事务失败回滚) */
    private void recordLaunchFacts(String projCode) {
        ArRefMapper.PrjRef project = OaTexts.hasText(projCode)
                ? refMapper.byCode(OaTexts.trim(projCode)) : null;
        if (project != null && project.pid() != null) {
            projectWindow.recordFinanceFact(project.pid(),
                    ProjectCustomerLockTypeEnum.INVOICE, "ar_invoice_launch");
            projectWindow.recordFinanceFact(project.pid(),
                    ProjectCustomerLockTypeEnum.RECEIVABLE, "ar_invoice_launch_ar");
        }
    }

    /** 关联行落库 (唯一索引兜底并发重复/抢占; 撞号整体回滚) */
    private void insertLinks(Long invoiceId, List<ArInvoiceLinkValidator.LinkInput> links) {
        for (ArInvoiceLinkValidator.LinkInput link : links) {
            FinInvoiceSettleLinkEntity row = new FinInvoiceSettleLinkEntity();
            row.setInvoiceId(invoiceId);
            row.setSettleCustomerId(link.settleId());
            row.setLinkAmount(link.amount());
            DupKeyGuard.guard(() -> linkMapper.insert(row), ArErrorCode.DUP_UKS);
        }
    }
}
