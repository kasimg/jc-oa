package com.jc.oa.customer.service;

import com.jc.oa.common.base.MasterDeleteSupport;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.customer.CustomerErrorCode;
import com.jc.oa.customer.entity.CusCustomerEntity;
import com.jc.oa.customer.mapper.CustomerDeleteRefMapper;
import com.jc.oa.customer.mapping.CustomerMapping;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 客户删除多行规则外置 (红线 I-24): 审批在途锁 + 前置状态 (停用) + 原因必填 +
 * 引用闸 (只拦未完结: 未终止项目 / 生效合同 / 未回款应收 / 未收款销项发票)。
 * 申请与通过执行同用本校验 (通过回调重校, 不满足抛错回滚审批终态)。
 */
@Component
@RequiredArgsConstructor
public class CustomerDeleteValidator {

    private static final int REASON_MAX = 500;

    private final CustomerDeleteRefMapper refMapper;

    /** 在途锁: 该客户存在审批中删除申请 → 所有写操作拒绝 (主档+子表全锁) */
    public void assertNotPendingDelete(long customerId) {
        boolean pending = refMapper.existsPending(MasterDeleteSupport.FORM_TYPE,
                MasterDeleteSupport.probe(MasterDeleteSupport.TARGET_CUSTOMER,
                        String.valueOf(customerId)));
        if (pending) {
            throw CustomerErrorCode.DELETE_PENDING.of();
        }
    }

    /** 申请前闸: 未在途 + 停用态 + 原因 + 引用闸 */
    public void assertApply(CusCustomerEntity current, String rawReason) {
        assertNotPendingDelete(current.getId());
        assertDeletable(current, rawReason);
    }

    /** 可删性 (申请/执行共用): 停用态 + 原因 + 引用闸 */
    public void assertDeletable(CusCustomerEntity current, String rawReason) {
        String reason = normalizedReason(rawReason);
        if (!CustomerConstants.STATUS_OFF.equals(CustomerMapping.statusText(current.getStatus()))) {
            throw CustomerErrorCode.DELETE_STATUS.of();
        }
        if (!OaTexts.hasText(reason)) {
            throw CustomerErrorCode.DELETE_REASON_REQUIRED.of();
        }
        if (reason.length() > REASON_MAX) {
            throw CustomerErrorCode.DELETE_REASON_TOO_LONG.of(REASON_MAX);
        }
        assertNoReferences(current.getId());
    }

    /** 未完结引用闸: 命中即点名类别/条数/示例编号; 已完结历史不拦 */
    private void assertNoReferences(long customerId) {
        List<String> hits = new ArrayList<>();
        add(hits, "未终止项目", refMapper.activeProjects(customerId));
        add(hits, "未结束合同", refMapper.activeContracts(customerId, OaTime.today()));
        add(hits, "已录入客户结算", refMapper.customerSettles(customerId));
        add(hits, "未回款应收", refMapper.unpaidReceivables(customerId));
        add(hits, "未收款销项发票", refMapper.unpaidOutInvoices(customerId));
        if (!hits.isEmpty()) {
            throw CustomerErrorCode.DELETE_REFERENCED.of(String.join("；", hits));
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

    private static String normalizedReason(String raw) {
        return OaTexts.trim(OaTexts.text(raw));
    }
}