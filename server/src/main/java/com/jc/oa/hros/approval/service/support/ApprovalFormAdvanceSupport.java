package com.jc.oa.hros.approval.service.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.mapper.ApprovalFormMapper;
import com.jc.oa.hros.approval.service.ApprovalChainService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 单据指针推进辅助 (企微导入试点刀 V277 自 {@code ApprovalWriteService} 拆出, 红线 G 巨文件只减不增):
 * 首审批节点指针回填 / 会签中间态指针刷新 / 首节点审批人集 / 终局清指针, 口径与原实现逐字一致。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class ApprovalFormAdvanceSupport {

    private final ApprovalFormMapper formMapper;
    private final ApprovalChainService chainService;

    /** 首审批节点指针 + current_seq (建链后回填) */
    public void pointToFirstApprover(ApprovalFormEntity form, List<ApprovalStepEntity> chain) {
        Integer first = chainService.nextApproverSeq(chain, 0);
        form.setCurrentSeq(first);
        ApprovalActSupport.pointerToSeq(form, chain, first);
    }

    /** 会签中间态指针刷新 (step/approver 指针清空, 只留 current_seq; updateById 空字段不落 → 显式 update) */
    public ApprovalFormEntity pointerRefresh(ApprovalFormEntity form) {
        formMapper.update(null, Wrappers.<ApprovalFormEntity>lambdaUpdate()
                .set(ApprovalFormEntity::getCurrentStepId, null)
                .set(ApprovalFormEntity::getCurrentApproverUserId, null)
                .set(ApprovalFormEntity::getCurrentSeq, form.getCurrentSeq())
                .eq(ApprovalFormEntity::getId, form.getId()));
        return form;
    }

    /** 首节点审批人 id 集 (发起通知用) */
    public List<Long> firstApproverIds(List<ApprovalStepEntity> chain) {
        Integer first = chainService.nextApproverSeq(chain, 0);
        return first == null ? List.of() : chainService.approverIdsAt(chain, first);
    }

    /**
     * 单据终局: 状态落定 + 清全部指针 (lambdaUpdate 显式 set null —— updateById 空字段
     * 默认不更新, 终态必须让「待我审批」谓词立刻失联)。
     */
    public void terminate(ApprovalFormEntity form, int status, String undoReason) {
        formMapper.update(null, Wrappers.<ApprovalFormEntity>lambdaUpdate()
                .set(ApprovalFormEntity::getStatus, status)
                .set(ApprovalFormEntity::getCurrentStepId, null)
                .set(ApprovalFormEntity::getCurrentApproverUserId, null)
                .set(ApprovalFormEntity::getCurrentSeq, null)
                .set(undoReason != null, ApprovalFormEntity::getUndoReason, undoReason)
                .eq(ApprovalFormEntity::getId, form.getId()));
        form.setStatus(status);
    }
}