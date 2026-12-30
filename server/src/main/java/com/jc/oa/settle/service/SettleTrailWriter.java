package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.service.BizTrailWriteService;
import com.jc.oa.project.service.ProjectNoQuery;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 供应商结算统一业务留痕写出 (ticket 02/06 补齐): 结算申请状态流转、结算单成单/付款/红冲/作废与
 * 付款登记均与业务数据同事务提交 (历史只追加); 单据标供应商可见并带供应商编号, 供门户在权限内查看
 * 本家执行侧流转, 不携带客户侧金额或内部说明。
 */
@Component
@RequiredArgsConstructor
public class SettleTrailWriter {

    private final BizTrailWriteService trailWrite;
    private final SettleLookupService lookup;
    private final ProjectNoQuery projectNoQuery;

    /** 单条申请状态流转 (提交/通过/驳回/撤回/成单); 仅入链后且非草稿/非撤回才标供应商可见 (ADR-0022) */
    public void applyStatus(SettleApplyEntity apply, int version, Integer fromStatus,
            Integer toStatus, String action, String reason, LocalDate occurredOn) {
        boolean supplierVisible = toStatus != null
                && !Integer.valueOf(SettleConstants.APPLY_STATUS_DRAFT).equals(toStatus)
                && !"CREATE".equalsIgnoreCase(action)
                && !"WITHDRAW".equalsIgnoreCase(action);
        trailWrite.recordStatusChange(new TrailStatusInput(applyDoc(apply, version, supplierVisible), occurredOn,
                action, TrailActorInput.currentUser(), OaTexts.trim(reason),
                stateText(fromStatus), stateText(toStatus)));
    }

    /** 整批申请状态流转 (同事务逐行留痕, 源状态取各行当前状态) */
    public void applyBatchStatus(List<SettleApplyEntity> rows, int version, Integer toStatus,
            String action, String reason, LocalDate occurredOn) {
        for (SettleApplyEntity row : rows) {
            applyStatus(row, version, row.getStatus(), toStatus, action, reason, occurredOn);
        }
    }

    /** 结算单状态流转 (成单/付款/红冲/作废) */
    public void billStatus(SettleBillEntity bill, Integer fromStatus, Integer toStatus,
            String action, String reason, LocalDate occurredOn) {
        List<String> codes = billProjectCodes(bill.getId());
        trailWrite.recordStatusChange(new TrailStatusInput(
                billDoc(bill, codes, versionOf(bill)), occurredOn, action,
                TrailActorInput.currentUser(), OaTexts.trim(reason),
                billStateText(fromStatus), billStateText(toStatus)));
    }

    /** 结算单字段变更 (红冲回减已付金额等, 动金额须带原因) */
    public void billChanges(SettleBillEntity bill, List<TrailFieldChangeInput> changes,
            String action, String reason, LocalDate occurredOn) {
        if (changes == null || changes.isEmpty()) {
            return;
        }
        List<String> codes = billProjectCodes(bill.getId());
        trailWrite.recordFieldChange(new TrailChangesInput(billDoc(bill, codes, versionOf(bill)),
                occurredOn, action, TrailActorInput.currentUser(), OaTexts.trim(reason), changes));
    }

    /** 供应商付款登记/红冲流转 (付款台账新增行) */
    public void paymentStatus(SettleBillEntity bill, SettleBillPaymentEntity payment,
            String fromStatus, String toStatus, String action, String reason, LocalDate occurredOn) {
        List<String> codes = billProjectCodes(bill.getId());
        trailWrite.recordStatusChange(new TrailStatusInput(paymentDoc(bill, payment, codes),
                occurredOn, action, TrailActorInput.currentUser(), OaTexts.trim(reason),
                fromStatus, toStatus));
    }

    private TrailDocumentInput applyDoc(SettleApplyEntity apply, int version, boolean supplierVisible) {
        String projectCode = OaTexts.text(lookup.projectCodes().get(apply.getProjectId()));
        TrailDocumentInput doc = new TrailDocumentInput(TrailDocTypeEnum.SETTLE_APPLY.code(), apply.getId(),
                OaTexts.text(apply.getCode()), version, projectCode,
                OaTexts.text(apply.getProjectName()), projectNoQuery.supNo(apply.getSupplierId()),
                OaTexts.text(apply.getSupplierName()));
        return supplierVisible ? doc.supplierVisible() : doc;
    }

    private TrailDocumentInput billDoc(SettleBillEntity bill, List<String> projectCodes, int version) {
        String projectName = projectCodes.size() == 1
                ? OaTexts.text(lookup.projectNamesByCode().get(projectCodes.get(0))) : "";
        return new TrailDocumentInput(TrailDocTypeEnum.SETTLE_BILL.code(), bill.getId(),
                OaTexts.text(bill.getCode()), version,
                projectCodes.isEmpty() ? "" : projectCodes.get(0), projectName,
                projectNoQuery.supNo(bill.getSupplierId()), OaTexts.text(bill.getSupplierName()))
                .withProjectCodes(projectCodes).supplierVisible();
    }

    private TrailDocumentInput paymentDoc(SettleBillEntity bill, SettleBillPaymentEntity payment,
            List<String> projectCodes) {
        String projectName = projectCodes.size() == 1
                ? OaTexts.text(lookup.projectNamesByCode().get(projectCodes.get(0))) : "";
        return new TrailDocumentInput(TrailDocTypeEnum.SETTLE_PAYMENT.code(), payment.getId(),
                OaTexts.text(bill.getCode()), versionOf(bill),
                projectCodes.isEmpty() ? "" : projectCodes.get(0), projectName,
                projectNoQuery.supNo(bill.getSupplierId()), OaTexts.text(bill.getSupplierName()))
                .withProjectCodes(projectCodes).supplierVisible();
    }

    private List<String> billProjectCodes(Long billId) {
        List<String> codes = billId == null ? null : lookup.billProjectCodes().get(billId);
        return codes == null ? List.of() : codes;
    }

    private static int versionOf(SettleBillEntity bill) {
        return bill.getVersion() == null || bill.getVersion() < 1 ? 1 : bill.getVersion();
    }

    private static String stateText(Integer status) {
        return status == null ? "" : SettleMapping.stateText(status);
    }

    private static String billStateText(Integer status) {
        return status == null ? "" : SettleMapping.billStateText(status);
    }
}
