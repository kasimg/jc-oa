package com.jc.oa.ar.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.dto.ArInvoiceLinkRequest;
import com.jc.oa.ar.dto.ArInvoiceUnlinkRequest;
import com.jc.oa.ar.dto.ArInvoiceView;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.entity.FinInvoiceSettleLinkEntity;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.ar.mapper.FinInvoiceSettleLinkMapper;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.reconcile.service.ReconcileDiffRecheckWriteService;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 发票补关联客户结算期 (ticket 04 / T06/T07): 一张票可合并本项目多期结算, 每笔结算至多关联一张票;
 * 关联只增加追溯关系并记全额含税关联金额, 不改变开票月/回款月、不重复计入金额。
 * 跨客户/跨项目/重复/并发抢占均拒绝; 失败事务整体回滚。
 */
@Service
@RequiredArgsConstructor
public class ArInvoiceLinkWriteService {

    private final FinInvoiceSettleLinkMapper linkMapper;
    private final ArRefMapper refMapper;
    private final ArInvoiceValidator validator;
    private final ArInvoiceLinkValidator linkValidator;
    private final ArInvoiceTrailWriter trailWriter;
    private final ArQueryService queryService;
    private final ReconcileDiffRecheckWriteService reconcileSync;

    /** /invoice-link */
    @Transactional
    public ArInvoiceView link(ArInvoiceLinkRequest req) {
        FinInvoiceEntity invoice = validator.requireInvoice(req.id());
        List<ArInvoiceLinkValidator.LinkInput> links = linkValidator.validate(invoice, req.settleIds());
        boolean firstLink = linkMapper.selectCount(Wrappers.<FinInvoiceSettleLinkEntity>lambdaQuery()
                .eq(FinInvoiceSettleLinkEntity::getInvoiceId, invoice.getId())) == 0;
        for (ArInvoiceLinkValidator.LinkInput link : links) {
            FinInvoiceSettleLinkEntity row = new FinInvoiceSettleLinkEntity();
            row.setInvoiceId(invoice.getId());
            row.setSettleCustomerId(link.settleId());
            row.setLinkAmount(link.amount());
            DupKeyGuard.guard(() -> linkMapper.insert(row), ArErrorCode.DUP_UKS);
        }
        if (firstLink) {
            ArRefMapper.PrjRef project = invoice.getProjectId() == null ? null
                    : refMapper.byId(invoice.getProjectId());
            trailWriter.recordLinked(invoice, project == null ? "" : project.pcode(),
                    project == null ? "" : project.pname(), links.size());
        }
        reconcileSync.recheckInvoice(invoice.getId());
        return queryService.invoiceRowOf(invoice.getId());
    }

    /** 客户结算金额更正后同事务同步关联记录 link_amount 为最新结算总额 (无关联空更新) */
    @Transactional
    public void syncSettleAmount(Long settleCustomerId, BigDecimal amount) {
        if (settleCustomerId == null) {
            return;
        }
        linkMapper.update(null, Wrappers.<FinInvoiceSettleLinkEntity>lambdaUpdate()
                .eq(FinInvoiceSettleLinkEntity::getSettleCustomerId, settleCustomerId)
                .eq(FinInvoiceSettleLinkEntity::getDeleted, false)
                .set(FinInvoiceSettleLinkEntity::getLinkAmount, OaMoneyUtils.cents(amount)));
    }

    /** /invoice-unlink: 解除指定客户结算期关联 (逻辑删), 留痕并触发重新核对 */
    @Transactional
    public ArInvoiceView unlink(ArInvoiceUnlinkRequest req) {
        FinInvoiceEntity invoice = validator.requireInvoice(req.id());
        linkValidator.validateUnlinkReason(req.reason());
        List<Long> settleIds = linkValidator.validateUnlink(invoice, req.settleIds());
        for (Long settleId : settleIds) {
            int removed = linkMapper.delete(Wrappers.<FinInvoiceSettleLinkEntity>lambdaQuery()
                    .eq(FinInvoiceSettleLinkEntity::getInvoiceId, invoice.getId())
                    .eq(FinInvoiceSettleLinkEntity::getSettleCustomerId, settleId));
            linkValidator.requireRemoved(removed);
        }
        boolean remaining = linkMapper.selectCount(Wrappers.<FinInvoiceSettleLinkEntity>lambdaQuery()
                .eq(FinInvoiceSettleLinkEntity::getInvoiceId, invoice.getId())) > 0;
        ArRefMapper.PrjRef project = invoice.getProjectId() == null ? null
                : refMapper.byId(invoice.getProjectId());
        trailWriter.recordUnlinked(invoice, project == null ? "" : project.pcode(),
                project == null ? "" : project.pname(), settleIds, remaining, req.reason());
        reconcileSync.recheckInvoice(invoice.getId());
        return queryService.invoiceRowOf(invoice.getId());
    }
}
