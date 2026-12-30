package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.PersonnelIdRequest;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelTransferMapper;
import com.jc.oa.hros.personnel.service.PersonnelTransferWriteService;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 异动 (form_type=4) 审批通过回写 handler (审批完结联动刀 2026-11-04, 翻 V143「纯展示不闸」):
 * 异动单通过 = 生效 —— 反查在途异动单 (approval_form_id 幂等锚, 人事侧异动页发起路径,
 * status=0 待生效) 走 {@link PersonnelTransferWriteService#confirm}: 新部门/岗位/职级写回
 * 主档 + 任职段收口开新段 + 岗位换绑角色。
 * 审批中心独立发起的异动单无新旧值载荷 (通用表单), 无在途人事单 = 留痕跳过
 * (异动联动的正道口径 = 人事侧异动页发起挂审批); confirm 业务闸拒 = 抛 BizException
 * 整体回滚审批 (强一致)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PersonnelTransferWritebackHandler implements ApprovalWritebackHandler {

    private final PersonnelTransferWriteService transferWriteService;
    private final PersonnelTransferMapper transferMapper;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.TRANSFER_JOB.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        PersonnelTransferEntity slip = transferMapper.selectOne(
                Wrappers.<PersonnelTransferEntity>lambdaQuery()
                        .eq(PersonnelTransferEntity::getApprovalFormId, event.formId())
                        .eq(PersonnelTransferEntity::getStatus, PersonnelConstants.TRANSFER_PENDING)
                        .orderByDesc(PersonnelTransferEntity::getId)
                        .last(PersonnelConstants.SQL_LIMIT_ONE));
        if (slip == null) {
            log.info(PersonnelFlowTexts.LOG_TRANSFER_NO_SLIP, event.formId());
            return;
        }
        transferWriteService.confirm(new PersonnelIdRequest(String.valueOf(slip.getId())));
        log.info(PersonnelFlowTexts.LOG_TRANSFER_WRITEBACK, event.formId(), slip.getId());
    }
}
