package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.BatchLeaveRequest;
import com.jc.oa.hros.personnel.dto.FlowBatchResultView;
import com.jc.oa.hros.personnel.dto.LeaveApplyRequest;
import com.jc.oa.hros.personnel.dto.LeaveCancelRequest;
import com.jc.oa.hros.personnel.dto.LeaveRevokeRequest;
import com.jc.oa.hros.personnel.dto.LeaveUpdateRequest;
import com.jc.oa.hros.personnel.dto.LeaveView;
import com.jc.oa.hros.personnel.dto.PersonnelIdRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.factory.PersonnelFactory;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelLeaveMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 离职写服务: 申请 (1/2 → 3, 记 before_status) / 确认 (3 → 4, 离职日已到) / 撤销 (原站 leave_revoke,
 * 回到指定在职态) / 放弃 (原站 cancel_leave, 回到发起前状态) / 批量离职 (逐条容错)。
 * 离职日驱动跑批由 {@link PersonnelLifecycleWriteService#sweepLeaveDates()} 承担
 * (原站「确认后停在 3 等日期到点转 4」的语义); 手动 confirm 未到日期仍显式报 PER-1026。
 */
@Service
@RequiredArgsConstructor
public class PersonnelLeaveWriteService {

    private final PersonnelLeaveMapper leaveMapper;
    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelEmployeeQueryService queryService;
    private final PersonnelFactory factory;
    private final PersonnelFlowRecordWriter flowWriter;
    private final PersonnelApprovalWriter approvalWriter;
    private final PersonnelLeaveValidator leaveValidator;
    private final PersonnelAccountStatusService accountStatusService;

    /** 发起离职: 枚举闸 + 日期闸 + 待确认唯一位, 建单并把员工置 3 */
    @Transactional
    public LeaveView apply(LeaveApplyRequest req) {
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(req.employeeId())));
        leaveValidator.checkApply(employee);
        LocalDate leaveDate = factory.requireDate(req.leaveDate());
        leaveValidator.checkLeaveDate(employee, leaveDate);
        PersonnelLeaveEntity slip = factory.leave(req, employee.getId(), leaveDate);
        slip.setBeforeStatus(employee.getWorkStatus());
        leaveMapper.insert(slip);
        if (Boolean.TRUE.equals(req.submitApproval())) {
            slip.setApprovalFormId(approvalWriter.create(ApprovalTypeEnum.RESIGN.code(),
                    employee.getId(), req.approverUserIds(),
                    String.format(PersonnelFlowTexts.APPROVAL_REASON_LEAVE,
                            OaTexts.text(employee.getEmpName()), OaTime.DATE.format(leaveDate)),
                    OaTime.DATE.format(leaveDate)));
            leaveMapper.updateById(slip);
        }
        employee.setWorkStatus(WorkStatusEnum.PRE_LEAVE.code());
        employeeMapper.updateById(employee);
        flowWriter.history(employee.getId(), String.format(PersonnelFlowTexts.HISTORY_LEAVE_APPLY,
                OaTexts.text(employee.getEmpName()), OaTime.DATE.format(leaveDate)), null);
        return queryService.toLeaveView(slip, employee.getEmpName());
    }

    /**
     * 调整离职信息 (形态照目标站 p21 行内动作): 仅待确认单可改, 枚举/日期闸同发起离职。
     * 只改单据四字段 + 备注, 不触状态机 (员工停在 3 待离职)。
     */
    @Transactional
    public LeaveView update(LeaveUpdateRequest req) {
        PersonnelLeaveEntity slip = PersonnelErrorCode.LEAVE_NOT_FOUND.require(
                leaveMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        leaveValidator.checkEditable(slip);
        leaveValidator.checkUpdateEnums(req.leaveType(), req.leaveReason());
        LocalDate leaveDate = factory.requireDate(req.leaveDate());
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeMapper.selectById(slip.getEmployeeId()));
        leaveValidator.checkLeaveDate(employee, leaveDate);
        // 刀⑤ D36: 类别/说明可清空 —— lambdaUpdate 显式 set null (updateById 跳 null 字段)
        leaveMapper.update(null, Wrappers.<PersonnelLeaveEntity>lambdaUpdate()
                .eq(PersonnelLeaveEntity::getId, slip.getId())
                .set(PersonnelLeaveEntity::getLeaveType, req.leaveType())
                .set(PersonnelLeaveEntity::getLeaveReason, req.leaveReason())
                .set(PersonnelLeaveEntity::getLeaveReasonDesc,
                        OaTexts.blankToNull(req.leaveReasonDesc()))
                .set(PersonnelLeaveEntity::getLeaveDate, leaveDate)
                .set(PersonnelLeaveEntity::getRemark, OaTexts.blankToNull(req.remark())));
        return queryService.toLeaveView(leaveMapper.selectById(slip.getId()), employee.getEmpName());
    }

    /** 确认离职: 单据待确认 + 离职日已到 → 员工 4; 已撤销 PER-1027, 已确认 PER-1025 */
    @Transactional
    public LeaveView confirm(PersonnelIdRequest req) {
        PersonnelLeaveEntity slip = PersonnelErrorCode.LEAVE_NOT_FOUND.require(
                leaveMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        leaveValidator.checkEditable(slip);
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeMapper.selectById(slip.getEmployeeId()));
        WorkStatusEnum status = WorkStatusEnum.ofCode(employee.getWorkStatus());
        leaveValidator.checkConfirm(slip, status);
        slip.setConfirmStatus(PersonnelConstants.LEAVE_CONFIRMED);
        slip.setConfirmedAt(OaTime.now());
        leaveMapper.updateById(slip);
        if (status != WorkStatusEnum.LEFT) {
            employee.setWorkStatus(WorkStatusEnum.LEFT.code());
            employeeMapper.updateById(employee);
            // 离职终态联动 (2026-11-04): 停登录账号 + 清在途会话 (即时生效)
            accountStatusService.disableOnLeave(employee.getId());
        }
        flowWriter.history(employee.getId(), String.format(PersonnelFlowTexts.HISTORY_LEAVE_CONFIRM,
                OaTexts.text(employee.getEmpName()), OaTime.DATE.format(slip.getLeaveDate())), null);
        return queryService.toLeaveView(slip, employee.getEmpName());
    }

    /** 撤销离职 (leave_revoke): 目标态只收 1/2, 待确认单置已撤销, 员工回目标态 */
    @Transactional
    public LeaveView revoke(LeaveRevokeRequest req) {
        Integer target = req.workStatus();
        leaveValidator.checkRevokeTarget(target);
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(req.id())));
        PersonnelLeaveEntity slip = requirePendingLeave(employee.getId());
        markCancelled(slip, PersonnelFlowTexts.DEFAULT_LEAVE_CANCEL_REASON);
        employee.setWorkStatus(target);
        employeeMapper.updateById(employee);
        // 离职撤销联动 (2026-11-04): 回在职恢复账号 (若因离职被停)
        accountStatusService.enableOnRestore(employee.getId());
        flowWriter.history(employee.getId(), String.format(PersonnelFlowTexts.HISTORY_LEAVE_REVOKE,
                OaTexts.text(employee.getEmpName())), null);
        return queryService.toLeaveView(slip, employee.getEmpName());
    }

    /** 放弃离职 (cancel_leave): 回到发起前状态 (legacy 无 before_status 折正式) */
    @Transactional
    public LeaveView cancel(LeaveCancelRequest req) {
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(req.empId())));
        PersonnelLeaveEntity slip = requirePendingLeave(employee.getId());
        markCancelled(slip, PersonnelFlowTexts.DEFAULT_LEAVE_CANCEL_REASON);
        employee.setWorkStatus(restoreStatusOf(slip));
        employeeMapper.updateById(employee);
        // 放弃离职联动 (2026-11-04): 回在职恢复账号 (若因离职被停)
        accountStatusService.enableOnRestore(employee.getId());
        flowWriter.history(employee.getId(), String.format(PersonnelFlowTexts.HISTORY_LEAVE_REVOKE,
                OaTexts.text(employee.getEmpName())), null);
        return queryService.toLeaveView(slip, employee.getEmpName());
    }

    /** 批量离职: 共用一条离职模型逐人套用, 逐行收错 (原站 batch_leave 口径) */
    @Transactional
    public FlowBatchResultView batch(BatchLeaveRequest req) {
        factory.requireDate(req.leaveDate());
        List<String> errors = new ArrayList<>();
        int success = 0;
        for (String rawId : req.empIds()) {
            try {
                apply(new LeaveApplyRequest(rawId, req.leaveType(), req.leaveReason(),
                        req.leaveReasonDesc(), req.leaveDate(), req.remark(), null, null));
                success++;
            } catch (BizException e) {
                errors.add(String.format(PersonnelFlowTexts.BATCH_ROW_FAILED,
                        OaTexts.text(rawId), e.getMessage()));
            }
        }
        return new FlowBatchResultView(success, errors.size(), errors,
                PersonnelFlowTexts.TIP_BATCH_LEAVE);
    }

    /** 待确认离职单 (唯一位保证至多一张; 无单 = PER-1029) */
    private PersonnelLeaveEntity requirePendingLeave(Long employeeId) {
        return PersonnelErrorCode.LEAVE_PENDING_NOT_FOUND.require(
                leaveMapper.selectList(Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                                .eq(PersonnelLeaveEntity::getEmployeeId, employeeId)
                                .eq(PersonnelLeaveEntity::getConfirmStatus,
                                        PersonnelConstants.LEAVE_PENDING)
                                .orderByDesc(PersonnelLeaveEntity::getId))
                        .stream().findFirst().orElse(null));
    }

    /** 撤销落单: 状态码 + 撤销时刻 + 原因 */
    private void markCancelled(PersonnelLeaveEntity slip, String reason) {
        slip.setConfirmStatus(PersonnelConstants.LEAVE_CANCELLED);
        slip.setCancelledAt(OaTime.now());
        slip.setCancelReason(reason);
        leaveMapper.updateById(slip);
    }

    /** 放弃离职回滚目标: before_status 只认 1/2, 其它折正式 */
    private Integer restoreStatusOf(PersonnelLeaveEntity slip) {
        Integer before = slip.getBeforeStatus();
        if (before == WorkStatusEnum.PROBATION.code() || before == WorkStatusEnum.FORMAL.code()) {
            return before;
        }
        return WorkStatusEnum.FORMAL.code();
    }
}
