package com.jc.oa.ar.service;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.dto.ArInvoiceFormInput;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.entity.FinReceivableEntity;
import com.jc.oa.ar.entity.FinReceivableReceiptEntity;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailAttachmentInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.dto.TrailSourceInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.service.BizTrailWriteService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 销项发票/应收单/客户回款统一业务留痕写出 (ticket 04/05): 登记原始凭证与 OCR 原值/确认值/差异、
 * 保存后更正前后值、关联结算状态、发票回款状态与客户回款到账流转, 均与业务数据同事务提交 (历史只追加)。
 */
@Component
@RequiredArgsConstructor
public class ArInvoiceTrailWriter {

    private final BizTrailWriteService trailWrite;

    /** 开票登记: 原始凭证 + OCR 原值 + 确认值 + 提交前差异 (业务发生日 = 票面开票日) */
    public void recordSource(FinInvoiceEntity inv, ArInvoiceFormInput.Fields fields,
            ArInvoiceFormInput.Attachment attachment, Map<String, Object> ocrRaw,
            Map<String, Object> confirmed) {
        List<TrailAttachmentInput> files = attachment == null ? List.of()
                : List.of(new TrailAttachmentInput("INV-" + OaTexts.text(inv.getId()),
                        attachment.name(), attachment.size(), attachment.type(), attachment.path()));
        String action = ocrRaw == null || ocrRaw.isEmpty() ? "CREATE" : "OCR_SAVE";
        trailWrite.recordSource(new TrailSourceInput(doc(inv, fields), fields.issuedOn(), action,
                TrailActorInput.currentUser(), "", files, ocrRaw, confirmed));
    }

    /** 保存后更正: 字段前后值 + 原因 + 递增版本 (业务发生日 = 更正后的票面开票日) */
    public void recordCorrection(FinInvoiceEntity inv, ArInvoiceFormInput.Fields fields,
            List<TrailFieldChangeInput> changes, String reason) {
        if (changes == null || changes.isEmpty()) {
            return;
        }
        trailWrite.recordFieldChange(new TrailChangesInput(doc(inv, fields), fields.issuedOn(),
                "CORRECT", TrailActorInput.currentUser(), OaTexts.trim(reason), changes));
    }

    /** 独立录入/开票生成应收单: 状态流转 新建 → 当前状态 (业务发生日 = 约定回款日/票面开票日) */
    public void recordReceivableCreated(FinReceivableEntity ar, String projectCode, String projectName,
            LocalDate occurredOn) {
        recordReceivableStatus(ar, projectCode, projectName, occurredOn, "CREATE", "",
                ArMapping.stateText(ar.getStatus()), "");
    }

    /** 应收单状态流转 (录入完成/确认回款): 前后状态与业务发生日 */
    public void recordReceivableStatus(FinReceivableEntity ar, String projectCode, String projectName,
            LocalDate occurredOn, String action, String fromStatus, String toStatus, String reason) {
        trailWrite.recordStatusChange(new TrailStatusInput(receivableDoc(ar, projectCode, projectName),
                occurredOn, action, TrailActorInput.currentUser(), OaTexts.trim(reason),
                fromStatus, toStatus));
    }

    /** 应收单字段变更 (独立录入补填票号/约定回款日) */
    public void recordReceivableChanges(FinReceivableEntity ar, String projectCode,
            String projectName, LocalDate occurredOn, String action, String reason,
            List<TrailFieldChangeInput> changes) {
        if (changes == null || changes.isEmpty()) {
            return;
        }
        trailWrite.recordFieldChange(new TrailChangesInput(receivableDoc(ar, projectCode, projectName),
                occurredOn, action, TrailActorInput.currentUser(), OaTexts.trim(reason), changes));
    }

    private static TrailDocumentInput receivableDoc(FinReceivableEntity ar, String projectCode,
            String projectName) {
        return new TrailDocumentInput(TrailDocTypeEnum.RECEIVABLE.code(), ar.getId(),
                OaTexts.text(ar.getCode()), 1, OaTexts.text(projectCode),
                OaTexts.text(projectName), "", "");
    }

    /** 未回款发票更正金额同步应收单: 应收单字段变更留痕 (同一原因) */
    public void recordReceivableSync(FinReceivableEntity ar, String projectCode, String projectName,
            LocalDate occurredOn, List<TrailFieldChangeInput> changes, String reason) {
        if (changes == null || changes.isEmpty()) {
            return;
        }
        TrailDocumentInput doc = new TrailDocumentInput(TrailDocTypeEnum.RECEIVABLE.code(),
                ar.getId(), ar.getCode(), 1, OaTexts.text(projectCode),
                OaTexts.text(projectName), "", "");
        trailWrite.recordFieldChange(new TrailChangesInput(doc, occurredOn, "CORRECT",
                TrailActorInput.currentUser(), OaTexts.trim(reason), changes));
    }

    /** 首次关联结算: 发票关联状态 待关联结算 → 已关联 */
    public void recordLinked(FinInvoiceEntity inv, String projectCode, String projectName, int settleCount) {
        int version = inv.getVersion() == null ? 1 : inv.getVersion();
        TrailDocumentInput doc = new TrailDocumentInput(TrailDocTypeEnum.SALES_INVOICE.code(),
                inv.getId(), inv.getInvoiceNo(), version, OaTexts.text(projectCode),
                OaTexts.text(projectName), "", "");
        trailWrite.recordStatusChange(new TrailStatusInput(doc, inv.getIssuedOn(), "LINK",
                TrailActorInput.currentUser(), "关联客户结算期 " + settleCount + " 笔",
                com.jc.oa.ar.ArConstants.LINK_STATUS_PENDING, com.jc.oa.ar.ArConstants.LINK_STATUS_LINKED));
    }

    /** 解除结算关联: 状态 已关联 → 剩余关联为空则回待关联结算 (业务发生日 = 票面开票日) */
    public void recordUnlinked(FinInvoiceEntity inv, String projectCode, String projectName,
            List<Long> settleIds, boolean remaining, String reason) {
        int version = inv.getVersion() == null ? 1 : inv.getVersion();
        TrailDocumentInput doc = new TrailDocumentInput(TrailDocTypeEnum.SALES_INVOICE.code(),
                inv.getId(), inv.getInvoiceNo(), version, OaTexts.text(projectCode),
                OaTexts.text(projectName), "", "");
        String ids = String.join(",", settleIds.stream().map(String::valueOf).toList());
        String detail = "解除客户结算期关联 " + settleIds.size() + " 笔（结算期 " + ids
                + "）：" + OaTexts.trim(reason);
        trailWrite.recordStatusChange(new TrailStatusInput(doc, inv.getIssuedOn(), "UNLINK",
                TrailActorInput.currentUser(), detail,
                com.jc.oa.ar.ArConstants.LINK_STATUS_LINKED,
                remaining ? com.jc.oa.ar.ArConstants.LINK_STATUS_LINKED
                        : com.jc.oa.ar.ArConstants.LINK_STATUS_PENDING));
    }

    /** 发票确认回款: 收款状态 未收款 → 已收款 (业务发生日 = 实际到账日) */
    public void recordPaid(FinInvoiceEntity inv, String projectCode, String projectName,
            LocalDate receivedOn) {
        TrailDocumentInput doc = new TrailDocumentInput(TrailDocTypeEnum.SALES_INVOICE.code(),
                inv.getId(), inv.getInvoiceNo(), inv.getVersion(), OaTexts.text(projectCode),
                OaTexts.text(projectName), "", "");
        trailWrite.recordStatusChange(new TrailStatusInput(doc, receivedOn, "CONFIRM",
                TrailActorInput.currentUser(), "",
                com.jc.oa.ar.ArConstants.PAY_UNPAID, com.jc.oa.ar.ArConstants.PAY_PAID));
    }

    /** 确认回款: 客户回款状态 应收单当前状态 → 已回款 (业务发生日 = 实际到账日, 操作时间 = created_at) */
    public void recordReceipt(FinReceivableEntity ar, FinReceivableReceiptEntity receipt,
            String projectCode, String projectName, LocalDate receivedOn, String reason) {
        TrailDocumentInput doc = new TrailDocumentInput(TrailDocTypeEnum.RECEIPT.code(),
                receipt.getId(), OaTexts.text(ar.getCode()), 1, OaTexts.text(projectCode),
                OaTexts.text(projectName), "", "");
        trailWrite.recordStatusChange(new TrailStatusInput(doc, receivedOn, "CONFIRM",
                TrailActorInput.currentUser(), OaTexts.trim(reason),
                ArMapping.stateText(ar.getStatus()), ArConstants.REC_PAID));
    }

    private static TrailDocumentInput doc(FinInvoiceEntity inv, ArInvoiceFormInput.Fields fields) {
        int version = inv.getVersion() == null ? 1 : inv.getVersion();
        return new TrailDocumentInput(TrailDocTypeEnum.SALES_INVOICE.code(), inv.getId(),
                inv.getInvoiceNo(), version, fields.target().projCode(),
                fields.target().projectName(), "", "");
    }
}
