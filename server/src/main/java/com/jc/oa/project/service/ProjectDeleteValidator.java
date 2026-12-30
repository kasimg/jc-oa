package com.jc.oa.project.service;

import com.jc.oa.common.base.MasterDeleteSupport;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.ProjectDeleteRefMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 项目删除多行规则外置 (红线 I-24): 审批在途锁 + 前置状态 (已终止 6) + 原因必填 +
 * 引用闸 (只拦未完结: 未付清结算 / 未回款应收 / 未收款发票 / 未付款报销 / 进行中基地任务)。
 */
@Component
@RequiredArgsConstructor
public class ProjectDeleteValidator {

    private static final int REASON_MAX = 500;

    private final ProjectDeleteRefMapper refMapper;

    /** 在途锁: 该项目存在审批中删除申请 → 所有项目写路径拒绝 (ProjectLogWriter 单一咽喉调此) */
    public void assertNotPendingDelete(long projectId) {
        boolean pending = refMapper.existsPending(MasterDeleteSupport.FORM_TYPE,
                MasterDeleteSupport.probe(MasterDeleteSupport.TARGET_PROJECT,
                        String.valueOf(projectId)));
        if (pending) {
            throw ProjectErrorCode.DELETE_PENDING.of();
        }
    }

    /** 申请前闸: 未在途 + 已终止 + 原因 + 引用闸 */
    public void assertApply(PrjProjectEntity current, String rawReason) {
        assertNotPendingDelete(current.getId());
        assertDeletable(current, rawReason);
    }

    /** 可删性 (申请/执行共用) */
    public void assertDeletable(PrjProjectEntity current, String rawReason) {
        String reason = OaTexts.trim(OaTexts.text(rawReason));
        if (current.getStatus() == null || current.getStatus() != ProjectMapping.STATUS_TERMINATED) {
            throw ProjectErrorCode.DELETE_STATUS.of();
        }
        if (!OaTexts.hasText(reason)) {
            throw ProjectErrorCode.DELETE_REASON_REQUIRED.of();
        }
        if (reason.length() > REASON_MAX) {
            throw ProjectErrorCode.DELETE_REASON_TOO_LONG.of(REASON_MAX);
        }
        assertNoReferences(current.getId());
    }

    private void assertNoReferences(long projectId) {
        List<String> hits = new ArrayList<>();
        add(hits, "未付清结算", refMapper.openSettles(projectId));
        add(hits, "已录入客户结算", refMapper.customerSettles(projectId));
        add(hits, "未删除项目专项费用", refMapper.projectSpecialExpenses(projectId));
        add(hits, "未回款应收", refMapper.unpaidReceivables(projectId));
        add(hits, "未收款发票", refMapper.unpaidInvoices(projectId));
        add(hits, "未付款报销", refMapper.unpaidReimbursements(projectId));
        add(hits, "进行中基地任务", refMapper.runningBaseTasks(projectId));
        if (!hits.isEmpty()) {
            throw ProjectErrorCode.DELETE_REFERENCED.of(String.join("；", hits));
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