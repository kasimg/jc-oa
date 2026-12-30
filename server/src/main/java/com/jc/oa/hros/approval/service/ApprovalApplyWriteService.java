package com.jc.oa.hros.approval.service;

import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.dto.ApprovalDetailView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审批发起窄门面 (包C 门面收窄刀, 2026-11-07): 审批域对外的唯一写口 —— 跨域只许「发起」
 * (19e 直调形态: 发起方需要返回单号续流程)。委托 {@link ApprovalWriteService#apply}
 * (同域内部全链: 闸→折算→路由→建单建链→通知), 事务默认传播 REQUIRED —— 消费方已有事务则
 * 加入 (payroll 发放批/人事单据发起同事务落单), 无事务则在此开启, 行为与直调一致。
 * 同意/驳回/撤销/催办/重提是审批域自己的交互动作, 不出本门面; 本类是
 * DomainFacadeTest.FACADE_ALLOWLIST 登记名 (跨域注入只认它, 不认全功能 ApprovalWriteService)。
 */
@Service
@RequiredArgsConstructor
public class ApprovalApplyWriteService {

    private final ApprovalWriteService approvalWriteService;

    /** 发起审批单, 回显详情 (含单号, 消费方折返回值续流程) */
    @Transactional
    public ApprovalDetailView apply(ApprovalApplyRequest req) {
        return approvalWriteService.apply(req);
    }
}
