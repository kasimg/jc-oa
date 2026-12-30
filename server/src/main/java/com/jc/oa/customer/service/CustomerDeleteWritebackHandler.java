package com.jc.oa.customer.service;

import com.jc.oa.common.base.MasterDeleteSupport;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.customer.CustomerErrorCode;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户删除审批回写 (supportsCustomType 兜底承接; 严格按 formType=2130 + ext 目标类型=customer 过滤):
 * 默认流程商务总监通过 → onApproved 同事务执行逻辑删 (失败抛错回滚审批终态)。
 * 驳回/撤销零副作用 (在途判读 status=1, 终态后主档自动解锁)。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class CustomerDeleteWritebackHandler implements ApprovalWritebackHandler {

    private final CustomerDeleteWriteService deleteService;

    @Override
    public Collection<Integer> supports() {
        return List.of();
    }

    @Override
    public boolean supportsCustomType() {
        return true;
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        if (event.formType() == null || event.formType() != MasterDeleteSupport.FORM_TYPE) {
            return;
        }
        if (!MasterDeleteSupport.TARGET_CUSTOMER.equals(MasterDeleteSupport.targetTypeOf(event.ext()))) {
            return;
        }
        Long id = OaTexts.longOr(OaTexts.trim(OaTexts.text(
                MasterDeleteSupport.targetIdOf(event.ext()))), null);
        CustomerErrorCode.NOT_FOUND.require(id);
        deleteService.executeDelete(id, MasterDeleteSupport.reasonOf(event.ext()));
    }
}