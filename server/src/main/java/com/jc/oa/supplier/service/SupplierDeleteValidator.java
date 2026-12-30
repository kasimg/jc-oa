package com.jc.oa.supplier.service;

import com.jc.oa.common.base.MasterDeleteSupport;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.mapper.SupplierDeleteRefMapper;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 供应商删除多行规则外置 (红线 I-24): 审批在途锁 + 前置状态 (停用) + 原因必填 +
 * 引用闸 (只拦未完结: 未付清结算申请/结算单、活跃项目计价挂接、待确认变更申请)。
 */
@Component
@RequiredArgsConstructor
public class SupplierDeleteValidator {

    private static final int REASON_MAX = 500;

    private final SupplierDeleteRefMapper refMapper;

    /** 在途锁: 该供应商存在审批中删除申请 → 所有写操作拒绝 (主档+子表全锁) */
    public void assertNotPendingDelete(long supplierId) {
        boolean pending = refMapper.existsPending(MasterDeleteSupport.FORM_TYPE,
                MasterDeleteSupport.probe(MasterDeleteSupport.TARGET_SUPPLIER,
                        String.valueOf(supplierId)));
        if (pending) {
            throw SupplierErrorCode.DELETE_PENDING.of();
        }
    }

    /** 停用前闸: 存在审批中申请 / 已结算未成单申请 / 未付清在用结算单即拦截并点名 */
    public void assertCanDisable(long supplierId) {
        List<String> hits = new ArrayList<>();
        add(hits, "审批中结算申请", refMapper.pendingSettleApplies(supplierId));
        add(hits, "已结算未成单申请", refMapper.settledUnbilledApplies(supplierId));
        add(hits, "未付清在用结算单", refMapper.openSettleBills(supplierId));
        if (!hits.isEmpty()) {
            throw SupplierErrorCode.DISABLE_REFERENCED.of(String.join("；", hits));
        }
    }

    /** 申请前闸: 未在途 + 停用态 + 原因 + 引用闸 */
    public void assertApply(SupSupplierEntity current, String rawReason) {
        assertNotPendingDelete(current.getId());
        assertDeletable(current, rawReason);
    }

    /** 可删性 (申请/执行共用) */
    public void assertDeletable(SupSupplierEntity current, String rawReason) {
        String reason = OaTexts.trim(OaTexts.text(rawReason));
        if (current.getStatus() == null
                || current.getStatus() != SupplierConstants.ARCHIVE_STATUS_DISABLED) {
            throw SupplierErrorCode.DELETE_STATUS.of();
        }
        if (!OaTexts.hasText(reason)) {
            throw SupplierErrorCode.DELETE_REASON_REQUIRED.of();
        }
        if (reason.length() > REASON_MAX) {
            throw SupplierErrorCode.DELETE_REASON_TOO_LONG.of(REASON_MAX);
        }
        assertNoReferences(current.getId());
    }

    private void assertNoReferences(long supplierId) {
        List<String> hits = new ArrayList<>();
        add(hits, "未付清结算申请", refMapper.openSettleApplies(supplierId));
        add(hits, "未付清结算单", refMapper.openSettleBills(supplierId));
        add(hits, "活跃项目计价引用", refMapper.activeProjectPricing(supplierId));
        add(hits, "待确认变更申请",
                refMapper.pendingChangeReqs(supplierId, SupplierConstants.REQ_PENDING));
        if (!hits.isEmpty()) {
            throw SupplierErrorCode.DELETE_REFERENCED.of(String.join("；", hits));
        }
    }

    private static void add(List<String> hits, String label, List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return;
        }
        List<String> sample = codes.stream().limit(3).toList();
        String tail = codes.size() > sample.size() ? " 等" : "";
        hits.add(label + " " + codes.size() + " 条（" + String.join("、", sample) + tail + "）");
    }
}