package com.jc.oa.ar.factory;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.dto.ArInvoiceFormInput;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.ar.entity.FinArDunningEntity;
import com.jc.oa.ar.entity.FinCustMapLogEntity;
import com.jc.oa.ar.entity.FinCustMapEntity;
import com.jc.oa.ar.entity.FinInvoiceLogEntity;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.entity.FinReceivableEntity;
import com.jc.oa.ar.entity.FinReceivableReceiptBatchEntity;
import com.jc.oa.ar.entity.FinReceivableReceiptEntity;
import com.jc.oa.ar.mapper.FinInvoiceMapper;
import com.jc.oa.ar.mapper.FinReceivableMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.ar.enums.ArInvoiceLogAction;
import com.jc.oa.ar.enums.ArCustMapLogAction;
import com.jc.oa.ar.service.ArCustMapService;
import com.jc.oa.ar.service.ArFlowService;
import com.jc.oa.ar.service.ArLogWriter;

/**
 * ar 域实体初始化出口: 发票/应收/回款/催收/客户映射行与其留痕行的「造行」单点。
 * 发号与默认值收这里, 业务 service 只管校验、编排与 insert;
 * update 局部更新走 LambdaUpdateWrapper, 不经本类。
 */
@Component
@RequiredArgsConstructor
public class ArFactory {

    private final FinInvoiceMapper invoiceMapper;
    private final FinReceivableMapper receivableMapper;

    /** 开票台账新行 (ticket 04): 按核对后的真实票号/票面日期/开票主体/票面金额落库, 版本 1 */
    public FinInvoiceEntity invoice(ArInvoiceFormInput.Launch input) {
        ArInvoiceFormInput.Fields f = input.fields();
        FinInvoiceEntity inv = new FinInvoiceEntity();
        inv.setInvoiceNo(f.invoiceNo());
        inv.setDirection(1);
        inv.setInvoiceType(f.type());
        inv.setIssuedOn(f.issuedOn());
        inv.setAmountIncl(f.amountIncl());
        inv.setAmountExcl(f.amountExcl());
        inv.setTaxAmount(f.taxAmount());
        inv.setTaxRate(f.taxRate());
        inv.setDeductType(f.deduct());
        inv.setPayState(0);
        inv.setCustomerId(f.target().customerId());
        inv.setProjectId(f.target().projectId());
        inv.setBuyerName(f.buyerName());
        inv.setBuyerTaxId(f.buyerTaxId());
        inv.setSellerName(f.sellerName());
        inv.setSellerTaxId(f.sellerTaxId());
        inv.setVersion(1);
        return inv;
    }

    /** 开票生成的应收新行: code=AR-yymm-NN 月内递增、state=已录入、due/gotAt 空、沿用项目归属与票号 */
    public FinReceivableEntity receivableFromInvoice(ArInvoiceFormInput.Launch input, FinInvoiceEntity inv) {
        ArInvoiceFormInput.Fields f = input.fields();
        FinReceivableEntity ar = new FinReceivableEntity();
        ar.setCode(ArMapping.nextArCode(receivableMapper, OaTime.today()));
        ar.setCustomerId(f.target().customerId());
        ar.setCustomerName(f.target().customerName());
        ar.setProjectId(f.target().projectId());
        ar.setProjectName(f.target().projectName());
        ar.setInvoiceId(inv.getId());
        ar.setInvoiceNo(inv.getInvoiceNo());
        ar.setAmount(f.amountIncl());
        ar.setStatus(1);
        ar.setDueOn(input.dueOn());
        return ar;
    }

    /** 手动录入的应收新行: 同上发号, due/票号/备注由表单给 */
    public FinReceivableEntity receivableManual(ArFlowService.ArchiveTarget target, BigDecimal amount,
            LocalDate dueOn, String invoiceNo, String remark) {
        FinReceivableEntity row = new FinReceivableEntity();
        row.setCode(ArMapping.nextArCode(receivableMapper, OaTime.today()));
        row.setCustomerId(target.customerId());
        row.setCustomerName(target.customerName());
        row.setProjectId(target.projectId());
        row.setProjectName(target.projectName());
        row.setAmount(amount);
        row.setStatus(1);
        row.setDueOn(dueOn);
        row.setInvoiceNo(invoiceNo);
        row.setRemark(remark);
        return row;
    }

    /** 回款到账记录新行 (ticket 05): 应收单金额/客户/项目快照 + 实际到账日; 批次号空=单笔 */
    public FinReceivableReceiptEntity receipt(FinReceivableEntity ar, LocalDate receivedOn, Long batchId) {
        FinReceivableReceiptEntity row = new FinReceivableReceiptEntity();
        row.setReceivableId(ar.getId());
        row.setReceivableCode(ar.getCode());
        row.setCustomerId(ar.getCustomerId());
        row.setProjectId(ar.getProjectId());
        row.setAmount(OaMoneyUtils.cents(ar.getAmount()));
        row.setReceivedOn(receivedOn);
        row.setBatchId(batchId);
        row.setSource(batchId == null ? ArConstants.RECEIPT_SOURCE_SINGLE
                : ArConstants.RECEIPT_SOURCE_BATCH);
        row.setOperatorName(ArLogWriter.currentName());
        return row;
    }

    /** 批量确认批次新行 (ticket 05): 同客户转账总额 + 共享实际到账日 + 单数 */
    public FinReceivableReceiptBatchEntity receiptBatch(FinReceivableEntity first,
            BigDecimal transferAmount, int count, LocalDate receivedOn) {
        FinReceivableReceiptBatchEntity row = new FinReceivableReceiptBatchEntity();
        row.setCustomerId(first.getCustomerId());
        row.setCustomerName(first.getCustomerName());
        row.setReceivedOn(receivedOn);
        row.setTransferAmount(OaMoneyUtils.cents(transferAmount));
        row.setReceiptCount(count);
        row.setOperatorName(ArLogWriter.currentName());
        return row;
    }

    /** 开票留痕 (V17 BR-AR-2: 开票写 CREATE 痕, 码与文案配对见 ArInvoiceLogAction) */
    public FinInvoiceLogEntity invoiceLog(FinInvoiceEntity inv, ArInvoiceFormInput.Launch input) {
        FinInvoiceLogEntity log = new FinInvoiceLogEntity();
        log.setInvoiceId(inv.getId());
        log.setAction(ArInvoiceLogAction.CREATE.code());
        log.setDetail(ArInvoiceLogAction.CREATE.format(input.fields().type(),
                ArMapping.moneyOut(inv.getAmountIncl()), input.fields().target().projCode()));
        log.setOperatorName(ArLogWriter.currentName());
        return log;
    }

    /** 催收明细一行 (dunning 计数列另 update) */
    public FinArDunningEntity dunning(long receivableId, int method, String content) {
        FinArDunningEntity d = new FinArDunningEntity();
        d.setReceivableId(receivableId);
        d.setMethod(method);
        d.setContent(content);
        d.setOperatorName(ArLogWriter.currentName());
        return d;
    }

    /** 客户映射新行 (pdf + 客户 id/名快照) */
    public FinCustMapEntity custMap(ArCustMapService.MapSaveTarget target) {
        FinCustMapEntity row = new FinCustMapEntity();
        row.setPdfName(target.pdf());
        row.setCustomerId(target.customerId());
        row.setCustomerName(target.customerName());
        return row;
    }

    /** 映射变更留痕一行 (原站「映射变更留痕」; 码与文案配对见 ArCustMapLogAction) */
    public FinCustMapLogEntity custMapLog(long mapId, ArCustMapLogAction action, Object... args) {
        FinCustMapLogEntity log = new FinCustMapLogEntity();
        log.setMapId(mapId);
        log.setAction(action.code());
        log.setDetail(action.format(args));
        log.setOperatorName(ArLogWriter.currentName());
        return log;
    }
}
