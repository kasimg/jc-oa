package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.BatchFormalizeRequest;
import com.jc.oa.hros.personnel.dto.EmployeeView;
import com.jc.oa.hros.personnel.dto.FlowBatchResultView;
import com.jc.oa.hros.personnel.dto.FormalApplyRequest;
import com.jc.oa.hros.personnel.dto.FormalizeRequest;
import com.jc.oa.hros.personnel.dto.ProbationAdjustRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFormalTaskEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.factory.PersonnelFactory;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFormalTaskMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 转正写服务 (P2 从员工写服务拆出, 端点契约不变): 转正/批量转正收口走单据 (V143),
 * 调整转正日期 (调试用期月数重算应转正日), 发起转正审批 (建待确认单 + 审批单)。
 * 状态机口径: 仅 1 试用可转正/调整; formalDate 空 = 当天 (提前/延后转正探测证实均放行)。
 */
@Service
@RequiredArgsConstructor
public class PersonnelFormalWriteService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelEmployeeQueryService queryService;
    private final PersonnelFactory factory;
    private final PersonnelFlowRecordWriter flowWriter;
    private final PersonnelEmpFormalTaskMapper formalTaskMapper;
    private final PersonnelApprovalWriter approvalWriter;

    /** 转正: 仅 1 试用可转正 → 2 正式; formalDate 空 = 当天 (提前/延后转正探测证实均放行) */
    @Transactional
    public EmployeeView formalize(FormalizeRequest req) {
        PersonnelEmployeeEntity e = requireEmployee(req.id());
        requireStatus(e, WorkStatusEnum.PROBATION);
        LocalDate formalDate = OaTexts.hasText(req.formalDate())
                ? factory.requireDate(req.formalDate()) : OaTime.today();
        doFormalize(e, formalDate, req.note(), null);
        return queryService.toView(e);
    }

    /** 批量转正: 逐条容错 (仅试用期可转; 其余逐行报错), 日期空 = 当天 */
    @Transactional
    public FlowBatchResultView batchFormalize(BatchFormalizeRequest req) {
        LocalDate formalDate = OaTexts.hasText(req.formalDate())
                ? factory.requireDate(req.formalDate()) : OaTime.today();
        List<String> errors = new ArrayList<>();
        int success = 0;
        for (String rawId : req.ids()) {
            PersonnelEmployeeEntity e = queryService.findOrNull(OrgIdUtils.parseOrNull(rawId));
            if (e == null) {
                errors.add(String.format(PersonnelFlowTexts.BATCH_ROW_FAILED, OaTexts.text(rawId),
                        PersonnelErrorCode.EMPLOYEE_NOT_FOUND.message()));
                continue;
            }
            if (WorkStatusEnum.ofCode(e.getWorkStatus()) != WorkStatusEnum.PROBATION) {
                errors.add(String.format(PersonnelFlowTexts.BATCH_ROW_FAILED, e.getEmpName(),
                        PersonnelErrorCode.STATUS_NOT_ALLOWED.of(
                                WorkStatusEnum.textOf(e.getWorkStatus())).getMessage()));
                continue;
            }
            doFormalize(e, formalDate, null, req.remark());
            success++;
        }
        String tips = success == 0
                ? PersonnelFlowTexts.TIP_BATCH_FORMAL_EMPTY : PersonnelFlowTexts.TIP_BATCH_FORMAL;
        return new FlowBatchResultView(success, errors.size(), errors, tips);
    }

    /** 调整转正日期: 改试用期月数重算应转正日, 仅试用期员工可调 (形态照目标站 p19 行内动作) */
    @Transactional
    public EmployeeView adjustProbation(ProbationAdjustRequest req) {
        PersonnelEmployeeEntity e = requireEmployee(req.id());
        requireStatus(e, WorkStatusEnum.PROBATION);
        factory.assertProbation(req.probationMonths(), true);
        e.setProbationMonths(req.probationMonths());
        employeeMapper.updateById(e);
        return queryService.toView(e);
    }

    /**
     * 发起转正审批 (P2 审批发起): 建待确认转正单 + 同事务建转正审批单回写 approval_form_id。
     * 员工保持试用; 审批通过由回写 handler (PersonnelFormalWritebackHandler) 自动转正,
     * doFormalize 会把待确认单就地升为已确认 (2026-11-04 联动刀, 原口径「HR 手动确认」保留为
     * 手动兜底路径)。在途待确认单唯一 (uk + PER-1109 显式报错)。
     */
    @Transactional
    public EmployeeView formalApply(FormalApplyRequest req) {
        PersonnelEmployeeEntity e = requireEmployee(req.id());
        requireStatus(e, WorkStatusEnum.PROBATION);
        if (hasPendingFormalTask(e.getId())) {
            throw PersonnelErrorCode.FORMAL_TASK_PENDING_EXISTS.of();
        }
        LocalDate formalDate = factory.requireDate(req.formalDate());
        PersonnelEmpFormalTaskEntity task = new PersonnelEmpFormalTaskEntity();
        task.setEmployeeId(e.getId());
        task.setFormalDate(formalDate);
        task.setProbationMonths(e.getProbationMonths());
        task.setNote(OaTexts.blankToNull(req.note()));
        task.setDepartmentId(e.getDepartmentId());
        task.setPositionId(e.getPositionId());
        task.setJobLevelId(e.getJobLevelId());
        task.setStatus(PersonnelConstants.FORMAL_PENDING);
        task.setApprovalFormId(approvalWriter.create(ApprovalTypeEnum.FORMAL.code(),
                e.getId(), req.approverUserIds(),
                String.format(PersonnelFlowTexts.APPROVAL_REASON_FORMAL, OaTexts.text(e.getEmpName()),
                        OaTime.DATE.format(formalDate)),
                OaTime.DATE.format(formalDate)));
        formalTaskMapper.insert(task);
        flowWriter.history(e.getId(), String.format(PersonnelFlowTexts.HISTORY_FORMAL_APPLY,
                OaTexts.text(e.getEmpName()), OaTime.DATE.format(formalDate)), null);
        return queryService.toView(e);
    }

    /**
     * 转正收口 (单条/批量共用): 员工 1→2 + formal_dt + 转正单据 (P2 单据化, V143)。
     * 已有待确认转正单 (审批发起预留) 就地升为已确认并回填本次口径; 无则新落已确认单
     * (确认时快照部门/岗位/职级/试用期, 台账转正记录页签数据源)。
     */
    private void doFormalize(PersonnelEmployeeEntity e, LocalDate formalDate, String taskNote,
            String historyRemark) {
        e.setFormalDt(formalDate);
        e.setWorkStatus(WorkStatusEnum.FORMAL.code());
        employeeMapper.updateById(e);
        int promoted = formalTaskMapper.update(null,
                Wrappers.<PersonnelEmpFormalTaskEntity>lambdaUpdate()
                        .eq(PersonnelEmpFormalTaskEntity::getEmployeeId, e.getId())
                        .eq(PersonnelEmpFormalTaskEntity::getStatus, PersonnelConstants.FORMAL_PENDING)
                        .set(PersonnelEmpFormalTaskEntity::getFormalDate, formalDate)
                        .set(PersonnelEmpFormalTaskEntity::getProbationMonths, e.getProbationMonths())
                        .set(PersonnelEmpFormalTaskEntity::getNote, OaTexts.blankToNull(taskNote))
                        .set(PersonnelEmpFormalTaskEntity::getDepartmentId, e.getDepartmentId())
                        .set(PersonnelEmpFormalTaskEntity::getPositionId, e.getPositionId())
                        .set(PersonnelEmpFormalTaskEntity::getJobLevelId, e.getJobLevelId())
                        .set(PersonnelEmpFormalTaskEntity::getStatus, PersonnelConstants.FORMAL_CONFIRMED));
        if (promoted == 0) {
            PersonnelEmpFormalTaskEntity task = new PersonnelEmpFormalTaskEntity();
            task.setEmployeeId(e.getId());
            task.setFormalDate(formalDate);
            task.setProbationMonths(e.getProbationMonths());
            task.setNote(OaTexts.blankToNull(taskNote));
            task.setDepartmentId(e.getDepartmentId());
            task.setPositionId(e.getPositionId());
            task.setJobLevelId(e.getJobLevelId());
            task.setStatus(PersonnelConstants.FORMAL_CONFIRMED);
            formalTaskMapper.insert(task);
        }
        flowWriter.history(e.getId(), String.format(PersonnelFlowTexts.HISTORY_FORMAL,
                OaTexts.text(e.getEmpName()), OaTime.DATE.format(formalDate)), historyRemark);
    }

    private boolean hasPendingFormalTask(Long employeeId) {
        return formalTaskMapper.selectCount(Wrappers.<PersonnelEmpFormalTaskEntity>lambdaQuery()
                .eq(PersonnelEmpFormalTaskEntity::getEmployeeId, employeeId)
                .eq(PersonnelEmpFormalTaskEntity::getStatus, PersonnelConstants.FORMAL_PENDING)) > 0;
    }

    private PersonnelEmployeeEntity requireEmployee(String rawId) {
        return PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(rawId)));
    }

    /** 状态机前置闸: 非期望态统一 PER-1008 带当前态文案 */
    private void requireStatus(PersonnelEmployeeEntity e, WorkStatusEnum expected) {
        if (WorkStatusEnum.ofCode(e.getWorkStatus()) != expected) {
            throw PersonnelErrorCode.STATUS_NOT_ALLOWED.of(WorkStatusEnum.textOf(e.getWorkStatus()));
        }
    }
}
