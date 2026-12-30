package com.jc.oa.ar.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.dto.ArConfirmPayBatchRequest;
import com.jc.oa.ar.dto.ArConfirmPayRequest;
import com.jc.oa.ar.dto.ArReceiptBatchView;
import com.jc.oa.ar.dto.ArReceivableView;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.entity.FinReceivableEntity;
import com.jc.oa.ar.entity.FinReceivableReceiptBatchEntity;
import com.jc.oa.ar.entity.FinReceivableReceiptEntity;
import com.jc.oa.ar.enums.ArLogAction;
import com.jc.oa.ar.factory.ArFactory;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.ar.mapper.FinInvoiceMapper;
import com.jc.oa.ar.mapper.FinReceivableMapper;
import com.jc.oa.ar.mapper.FinReceivableReceiptBatchMapper;
import com.jc.oa.ar.mapper.FinReceivableReceiptMapper;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.project.enums.ProjectCustomerLockTypeEnum;
import com.jc.oa.project.service.ProjectCrossWriteService;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.trim;

/**
 * 客户回款确认写链 (reconcile ticket 05): 单笔/跨项目批量一次确认全额到账并记录实际到账日。
 * 行锁 (SELECT ... FOR UPDATE) 串行化同一应收单的并发单笔/批量确认: 仅一次有效回款、
 * 一次成功留痕, 已收单拒绝 (AR-0002) 且失败事务整体回滚; 回款按实际到账月与应收单项目归集,
 * 批量转账总额只作核对依据不二次计入; 回款事实不改写结算关联或发票金额。
 */
@Service
@RequiredArgsConstructor
public class ArReceiptWriteService {

    private final FinReceivableMapper receivableMapper;
    private final FinReceivableReceiptMapper receiptMapper;
    private final FinReceivableReceiptBatchMapper batchMapper;
    private final FinInvoiceMapper invoiceMapper;
    private final ArRefMapper refMapper;
    private final ArProjectAdvancer projectAdvance;
    private final ArLogWriter logs;
    private final ArQueryService queryService;
    private final ArReceiptQueryService receiptQueryService;
    private final ArFactory factory;
    private final ArReceiptValidator validator;
    private final ArInvoiceTrailWriter trailWriter;
    private final ProjectCrossWriteService projectWindow;

    /** /confirm-pay: 单笔确认全额到账 (实际到账日必填); 已回款 → AR-0002; 写回款行+日志+时间线 */
    @Transactional
    public ArReceivableView confirmPay(ArConfirmPayRequest req) {
        FinReceivableEntity current = lockByCode(req == null ? null : req.id());
        validator.requireUnpaid(current);
        LocalDate receivedOn = validator.requireReceivedOn(req == null ? null : req.receivedOn());
        projectWindow.recordFinanceFact(current.getProjectId(),
                ProjectCustomerLockTypeEnum.RECEIPT, "ar_confirm_pay");
        applyReceipt(current, receivedOn, null, "");
        return queryService.rowOf(current.getId());
    }

    /** /confirm-pay-batch: 同一客户跨项目批量确认 (一次到账日, 合计=转账金额); 任一失败整体回滚 */
    @Transactional
    public ArReceiptBatchView confirmPayBatch(ArConfirmPayBatchRequest req) {
        ArConfirmPayBatchRequest safe = req == null
                ? new ArConfirmPayBatchRequest(null, null, null) : req;
        List<String> codes = validator.requireBatchIds(safe.ids());
        LocalDate receivedOn = validator.requireReceivedOn(safe.receivedOn());
        BigDecimal transfer = validator.requireTransferAmount(safe.transferAmount());
        List<FinReceivableEntity> rows = receivableMapper.selectList(
                Wrappers.<FinReceivableEntity>lambdaQuery()
                        .in(FinReceivableEntity::getCode, codes)
                        .orderByAsc(FinReceivableEntity::getId)
                        .last(OaConstants.SQL_FOR_UPDATE));
        validator.requireBatchRows(rows, codes);
        validator.requireSameCustomer(rows);
        validator.requireAllUnpaid(rows);
        validator.requireTransferMatches(rows, transfer);
        rows.stream().map(FinReceivableEntity::getProjectId).filter(Objects::nonNull)
                .distinct().sorted().forEach(id -> projectWindow.recordFinanceFact(id,
                        ProjectCustomerLockTypeEnum.RECEIPT, "ar_confirm_pay_batch"));
        FinReceivableReceiptBatchEntity batch = factory.receiptBatch(rows.get(0), transfer,
                rows.size(), receivedOn);
        batchMapper.insert(batch);
        String reason = "批量确认收款批次 " + batch.getId();
        for (FinReceivableEntity ar : rows) {
            applyReceipt(ar, receivedOn, batch.getId(), reason);
        }
        List<Long> ids = rows.stream().map(FinReceivableEntity::getId).toList();
        return new ArReceiptBatchView(String.valueOf(batch.getId()), rows.size(),
                ArMapping.date(receivedOn), ArMapping.moneyOut(transfer),
                ArMapping.moneyOut(validator.sumAmount(rows)), queryService.rowsOf(ids),
                receiptQueryService.byBatchId(batch.getId()));
    }

    /** 单行应收加排他锁 (按单号; 缺/空 → AR-0001), 并发确认串行化在此 */
    private FinReceivableEntity lockByCode(String code) {
        String trimmed = trim(code);
        FinReceivableEntity row = !hasText(trimmed) ? null
                : receivableMapper.selectOne(Wrappers.<FinReceivableEntity>lambdaQuery()
                        .eq(FinReceivableEntity::getCode, trimmed)
                        .last(OaConstants.SQL_FOR_UPDATE));
        return ArErrorCode.NOT_FOUND.require(row);
    }

    /** 落一笔回款: 回款行 + 应收置已回款/实际到账日 + 日志 + 发票同步 + 项目推进 + 业务时间线 */
    private void applyReceipt(FinReceivableEntity ar, LocalDate receivedOn, Long batchId, String reason) {
        FinReceivableReceiptEntity receipt = factory.receipt(ar, receivedOn, batchId);
        receiptMapper.insert(receipt);
        receivableMapper.update(null, new LambdaUpdateWrapper<FinReceivableEntity>()
                .eq(FinReceivableEntity::getId, ar.getId())
                .set(FinReceivableEntity::getStatus, ArConstants.REC_STATUS_PAID)
                .set(FinReceivableEntity::getReceivedOn, receivedOn)
                .set(FinReceivableEntity::getUpdatedAt, OaTime.now()));
        logs.add(ar.getId(), ArLogAction.RECEIVE);
        markInvoicePaid(ar, receivedOn);
        projectAdvance.advanceToReceived(ar.getProjectId());
        recordReceiptTrail(ar, receipt, receivedOn, reason);
    }

    /** 关联销项发票收款态同步 已收款 + 发票状态流转留痕 (手填票号无 invoice_id 不联动) */
    private void markInvoicePaid(FinReceivableEntity ar, LocalDate receivedOn) {
        if (ar.getInvoiceId() == null) {
            return;
        }
        FinInvoiceEntity inv = invoiceMapper.selectById(ar.getInvoiceId());
        if (inv == null) {
            return;
        }
        invoiceMapper.update(null, new LambdaUpdateWrapper<FinInvoiceEntity>()
                .eq(FinInvoiceEntity::getId, inv.getId())
                .set(FinInvoiceEntity::getPayState, 1)
                .set(FinInvoiceEntity::getUpdatedAt, OaTime.now()));
        ArRefMapper.PrjRef project = inv.getProjectId() == null ? null : refMapper.byId(inv.getProjectId());
        trailWriter.recordPaid(inv, project == null ? "" : project.pcode(),
                project == null ? "" : project.pname(), receivedOn);
    }

    /** 回款记录写入业务时间线: 业务发生日=实际到账日, 操作时间=确认时刻 */
    private void recordReceiptTrail(FinReceivableEntity ar, FinReceivableReceiptEntity receipt,
            LocalDate receivedOn, String reason) {
        ArRefMapper.PrjRef project = ar.getProjectId() == null ? null : refMapper.byId(ar.getProjectId());
        String pcode = project == null ? "" : project.pcode();
        String pname = project == null ? "" : project.pname();
        trailWriter.recordReceivableStatus(ar, pcode, pname, receivedOn, "CONFIRM",
                ArMapping.stateText(ar.getStatus()), ArConstants.REC_PAID, reason);
        trailWriter.recordReceipt(ar, receipt, pcode, pname, receivedOn, reason);
    }
}
