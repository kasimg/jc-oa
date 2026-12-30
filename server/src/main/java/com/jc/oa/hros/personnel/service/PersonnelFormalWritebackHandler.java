package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.FormalizeRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFormalTaskEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFormalTaskMapper;
import com.jc.oa.hros.personnel.service.PersonnelFormalWriteService;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 转正 (form_type=2) 审批通过回写 handler (审批完结联动刀 2026-11-04, 翻 V143「纯展示不闸」):
 * 转正单通过 = 生效转正 —— 反查在途转正单 (approval_form_id 幂等锚, 人事侧 formal-apply
 * 发起路径) 命中即按单据转正; 未命中 (审批中心独立发起) 按 ext.employeeId。统一走
 * {@link PersonnelFormalWriteService#formalize}: 员工 1→2 + formal_dt + 在途待确认单
 * 就地升已确认。转正日 = 事件 startDate ?: 单据 formalDate ?: 当天。
 * 强一致: 员工不在试用态 (已被其它路径转正/离职) = 抛 BizException 整体回滚审批;
 * 无单且 ext 缺 employeeId = 留痕跳过不炸审批人。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PersonnelFormalWritebackHandler implements ApprovalWritebackHandler {

    private final PersonnelFormalWriteService formalWriteService;
    private final PersonnelEmpFormalTaskMapper formalTaskMapper;
    private final PersonnelApprovalWritebackSupport support;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.FORMAL.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        PersonnelEmpFormalTaskEntity task = formalTaskMapper.selectOne(
                Wrappers.<PersonnelEmpFormalTaskEntity>lambdaQuery()
                        .eq(PersonnelEmpFormalTaskEntity::getApprovalFormId, event.formId())
                        .eq(PersonnelEmpFormalTaskEntity::getStatus, PersonnelConstants.FORMAL_PENDING)
                        .orderByDesc(PersonnelEmpFormalTaskEntity::getId)
                        .last(PersonnelConstants.SQL_LIMIT_ONE));
        Long employeeId;
        String formalDate;
        if (task != null) {
            employeeId = task.getEmployeeId();
            formalDate = OaTexts.blankToNull(event.startDate());
            if (formalDate == null && task.getFormalDate() != null) {
                formalDate = OaTime.DATE.format(task.getFormalDate());
            }
        } else {
            employeeId = support.employeeIdOf(support.extOf(event));
            formalDate = OaTexts.blankToNull(event.startDate());
        }
        if (employeeId == null) {
            log.info(PersonnelFlowTexts.LOG_FORMAL_NO_TARGET, event.formId());
            return;
        }
        // formalDate null = formalize 内部折当天 (与手动转正同口径)
        formalWriteService.formalize(new FormalizeRequest(
                String.valueOf(employeeId), formalDate, null));
        log.info(PersonnelFlowTexts.LOG_FORMAL_WRITEBACK, event.formId(), employeeId,
                formalDate == null ? OaTime.DATE.format(OaTime.today()) : formalDate);
    }
}
