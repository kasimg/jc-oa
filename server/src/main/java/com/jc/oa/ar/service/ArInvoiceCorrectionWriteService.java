package com.jc.oa.ar.service;

import com.jc.oa.ar.dto.ArInvoiceFormInput;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.dto.ArInvoiceUpdateRequest;
import com.jc.oa.ar.dto.ArInvoiceView;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.entity.FinInvoiceSettleLinkEntity;
import com.jc.oa.ar.entity.FinReceivableEntity;
import com.jc.oa.ar.mapper.FinInvoiceMapper;
import com.jc.oa.ar.mapper.FinInvoiceSettleLinkMapper;
import com.jc.oa.ar.mapper.FinReceivableMapper;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.reconcile.service.ReconcileDiffRecheckWriteService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 保存后更正发票 (ticket 04 / T08/T16): 关键字段更正必须填写原因并记录前后值入时间线;
 * 未回款发票金额更正同步更新关联应收单; 已回款发票保留原到账日与到账金额 (差异经视图 receiptDiff 可查),
 * 仅同步票号/客户/项目快照; 有关联结算期时禁止改客户/项目归属。
 */
@Service
@RequiredArgsConstructor
public class ArInvoiceCorrectionWriteService {

    private final FinInvoiceMapper invoiceMapper;
    private final FinReceivableMapper receivableMapper;
    private final FinInvoiceSettleLinkMapper linkMapper;
    private final ArInvoiceValidator validator;
    private final ArInvoiceTrailWriter trailWriter;
    private final ArQueryService queryService;
    private final ReconcileDiffRecheckWriteService reconcileSync;

    /** /invoice-update */
    @Transactional
    public ArInvoiceView update(ArInvoiceUpdateRequest req) {
        FinInvoiceEntity existing = validator.requireInvoice(req.id());
        boolean hasLinks = linkMapper.selectCount(Wrappers.<FinInvoiceSettleLinkEntity>lambdaQuery()
                .eq(FinInvoiceSettleLinkEntity::getInvoiceId, existing.getId())) > 0;
        ArInvoiceFormInput.Update input = validator.validateUpdate(existing, req, hasLinks);
        if (input.changes().isEmpty()) {
            return queryService.invoiceRowOf(existing.getId());
        }
        applyFields(existing, input.fields());
        DupKeyGuard.guard(() -> invoiceMapper.updateById(existing), ArErrorCode.DUP_UKS);
        syncReceivable(existing, input.fields(), req.reason());
        trailWriter.recordCorrection(existing, input.fields(), input.changes(), req.reason());
        reconcileSync.recheckInvoice(existing.getId());
        return queryService.invoiceRowOf(existing.getId());
    }

    private static void applyFields(FinInvoiceEntity row, ArInvoiceFormInput.Fields f) {
        row.setInvoiceNo(f.invoiceNo());
        row.setIssuedOn(f.issuedOn());
        row.setInvoiceType(f.type());
        row.setTaxRate(f.taxRate());
        row.setDeductType(f.deduct());
        row.setAmountIncl(f.amountIncl());
        row.setAmountExcl(f.amountExcl());
        row.setTaxAmount(f.taxAmount());
        row.setBuyerName(f.buyerName());
        row.setBuyerTaxId(f.buyerTaxId());
        row.setSellerName(f.sellerName());
        row.setSellerTaxId(f.sellerTaxId());
        row.setCustomerId(f.target().customerId());
        row.setProjectId(f.target().projectId());
        row.setVersion((row.getVersion() == null ? 1 : row.getVersion()) + 1);
    }

    /** 同步开票生成的应收单: 未回款同步金额; 已回款保留到账事实; 票号/客户/项目快照随更正 */
    private void syncReceivable(FinInvoiceEntity inv, ArInvoiceFormInput.Fields f, String reason) {
        FinReceivableEntity ar = firstReceivable(inv.getId());
        if (ar == null) {
            return;
        }
        boolean paid = Integer.valueOf(ArConstants.REC_STATUS_PAID).equals(ar.getStatus());
        List<TrailFieldChangeInput> changes = new ArrayList<>();
        LambdaUpdateWrapper<FinReceivableEntity> update = Wrappers.<FinReceivableEntity>lambdaUpdate()
                .eq(FinReceivableEntity::getId, ar.getId());
        boolean dirty = syncAmount(ar, paid, f.amountIncl(), update, changes);
        dirty |= syncInvoiceNo(ar, f.invoiceNo(), update, changes);
        dirty |= syncCustomer(ar, f.target(), update, changes);
        dirty |= syncProject(ar, f.target(), update, changes);
        if (!dirty) {
            return;
        }
        update.set(FinReceivableEntity::getUpdatedAt, OaTime.now());
        receivableMapper.update(null, update);
        trailWriter.recordReceivableSync(ar, f.target().projCode(), f.target().projectName(),
                f.issuedOn(), changes, reason);
    }

    private FinReceivableEntity firstReceivable(Long invoiceId) {
        List<FinReceivableEntity> rows = receivableMapper.selectList(
                Wrappers.<FinReceivableEntity>lambdaQuery()
                        .eq(FinReceivableEntity::getInvoiceId, invoiceId)
                        .orderByAsc(FinReceivableEntity::getId));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static boolean syncAmount(FinReceivableEntity ar, boolean paid, BigDecimal amount,
            LambdaUpdateWrapper<FinReceivableEntity> update, List<TrailFieldChangeInput> changes) {
        if (paid || !amountDiffers(ar.getAmount(), amount)) {
            return false;
        }
        update.set(FinReceivableEntity::getAmount, amount);
        changes.add(TrailFieldChangeInput.of("amount", "金额",
                OaMoneyUtils.moneyText(ar.getAmount()), OaMoneyUtils.moneyText(amount)));
        return true;
    }

    private static boolean syncInvoiceNo(FinReceivableEntity ar, String invoiceNo,
            LambdaUpdateWrapper<FinReceivableEntity> update, List<TrailFieldChangeInput> changes) {
        if (Objects.equals(OaTexts.text(ar.getInvoiceNo()), invoiceNo)) {
            return false;
        }
        update.set(FinReceivableEntity::getInvoiceNo, invoiceNo);
        changes.add(TrailFieldChangeInput.of("invoiceNo", "票号",
                OaTexts.text(ar.getInvoiceNo()), invoiceNo));
        return true;
    }

    private static boolean syncCustomer(FinReceivableEntity ar, ArInvoiceFormInput.Target target,
            LambdaUpdateWrapper<FinReceivableEntity> update, List<TrailFieldChangeInput> changes) {
        if (Objects.equals(ar.getCustomerId(), target.customerId())) {
            return false;
        }
        update.set(FinReceivableEntity::getCustomerId, target.customerId())
                .set(FinReceivableEntity::getCustomerName, target.customerName());
        changes.add(TrailFieldChangeInput.of("customer", "客户",
                OaTexts.text(ar.getCustomerId()), OaTexts.text(target.customerId())));
        return true;
    }

    private static boolean syncProject(FinReceivableEntity ar, ArInvoiceFormInput.Target target,
            LambdaUpdateWrapper<FinReceivableEntity> update, List<TrailFieldChangeInput> changes) {
        if (Objects.equals(ar.getProjectId(), target.projectId())) {
            return false;
        }
        update.set(FinReceivableEntity::getProjectId, target.projectId())
                .set(FinReceivableEntity::getProjectName, target.projectName());
        changes.add(TrailFieldChangeInput.of("project", "项目",
                OaTexts.text(ar.getProjectId()), target.projCode()));
        return true;
    }

    private static boolean amountDiffers(BigDecimal left, BigDecimal right) {
        return OaMoneyUtils.cents(left).compareTo(OaMoneyUtils.cents(right)) != 0;
    }
}
