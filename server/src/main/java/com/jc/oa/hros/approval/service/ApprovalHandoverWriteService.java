package com.jc.oa.hros.approval.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalHandoverRequest;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.enums.ApprovalNodeKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalStatusEnum;
import com.jc.oa.hros.approval.factory.ApprovalFactory;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.mapper.ApprovalFormMapper;
import com.jc.oa.hros.approval.mapper.ApprovalStepMapper;
import com.jc.oa.hros.approval.notify.ApprovalNotifyTemplateSource;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审批交接写服务 (V158, 原站 abnormal/flow 形态): from 名下在途单据整体移交 to——
 * ① 全部未处理审批行换人 (含未来节点, 单据状态不限审批中以外的终态行本就无未处理行);
 * ② 审批中单据 current_approver_user_id 指针同步 (多人节点指针本为 null 不动);
 * ③ 接收人一条站内信汇总 (不逐单轰炸)。不改路由规则 (「按替换规则顶替后续节点」的
 *    规则编辑面不在此刀, 原站同页签能力按需后置)。
 */
@Service
@RequiredArgsConstructor
public class ApprovalHandoverWriteService {

    private final ApprovalStepMapper stepMapper;
    private final ApprovalFormMapper formMapper;
    private final ApprovalQueryService queryService;
    private final ApprovalFactory factory;
    private final NotifyWriteService notifyWriteService;

    /** 交接: 回实际换人行数 (0 也算成功 —— 无在途单的离职人同样可交); 双方同一人 APR-1087 */
    @Transactional
    public int handover(ApprovalHandoverRequest req) {
        Long fromUser = factory.resolveApprovers(List.of(req.fromUserId()),
                queryService.activeUserIds()).stream().findFirst()
                .orElseThrow(ApprovalErrorCode.HANDOVER_PARAM_INVALID::of);
        Long toUser = factory.resolveApprovers(List.of(req.toUserId()),
                queryService.activeUserIds()).stream().findFirst()
                .orElseThrow(ApprovalErrorCode.HANDOVER_PARAM_INVALID::of);
        if (fromUser.equals(toUser)) {
            throw ApprovalErrorCode.HANDOVER_PARAM_INVALID.of();
        }
        List<ApprovalStepEntity> pending = stepMapper.selectList(
                Wrappers.<ApprovalStepEntity>lambdaQuery()
                        .eq(ApprovalStepEntity::getApproverUserId, fromUser)
                        .isNull(ApprovalStepEntity::getAction)
                        .eq(ApprovalStepEntity::getNodeKind,
                                ApprovalNodeKindEnum.APPROVER.code()));
        for (ApprovalStepEntity step : pending) {
            step.setApproverUserId(toUser);
            stepMapper.updateById(step);
        }
        formMapper.update(null, Wrappers.<ApprovalFormEntity>lambdaUpdate()
                .set(ApprovalFormEntity::getCurrentApproverUserId, toUser)
                .eq(ApprovalFormEntity::getCurrentApproverUserId, fromUser)
                .eq(ApprovalFormEntity::getStatus, ApprovalStatusEnum.RUNNING.code()));
        if (!pending.isEmpty()) {
            notifyWriteService.send(ApprovalNotifyTemplateSource.HANDOVER,
                    new ApprovalNotifyTemplateSource.HandoverVars(
                            OaTexts.text(queryService.nicknameOf(fromUser)),
                            String.valueOf(pending.size())),
                    Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, List.of(toUser)));
        }
        return pending.size();
    }
}
