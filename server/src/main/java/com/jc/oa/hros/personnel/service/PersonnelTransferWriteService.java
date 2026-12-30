package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.BatchIdsRequest;
import com.jc.oa.hros.personnel.dto.FlowBatchResultView;
import com.jc.oa.hros.personnel.dto.PersonnelIdRequest;
import com.jc.oa.hros.personnel.dto.TransferApplyRequest;
import com.jc.oa.hros.personnel.dto.TransferCancelRequest;
import com.jc.oa.hros.personnel.dto.TransferView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import com.jc.oa.hros.personnel.enums.TransferTaskTypeEnum;
import com.jc.oa.hros.personnel.factory.PersonnelFactory;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelTransferMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelFlowMapping;
import com.jc.oa.system.sysadmin.service.SysAccountLinkWriteService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 异动写服务: 发起 (旧值快照 + 在途唯一 + 无变化/生效日闸) / 确认 (写回主档 + 任职段收口开新段
 * + 人事动态) / 撤销 (幂等) / 批量删除 (含已生效单, 对齐原站 batch delete 行为)。
 * 生效日一期只作展示与留痕: confirm 即落主档, 不做日期驱动跑批 (原站按生效日到点生效, 有意偏离)。
 */
@Service
@RequiredArgsConstructor
public class PersonnelTransferWriteService {

    private final PersonnelTransferMapper transferMapper;
    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelEmployeeQueryService queryService;
    private final PersonnelFactory factory;
    private final PersonnelFlowRecordWriter flowWriter;
    private final PersonnelApprovalWriter approvalWriter;
    private final PersonnelTransferValidator transferValidator;
    private final SysAccountLinkWriteService accountLinkService;

    /** 发起异动: 员工须在 1/2, 目标至少一项且真存在, 无在途单, 新旧值不得全同 */
    @Transactional
    public TransferView apply(TransferApplyRequest req) {
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(req.employeeId())));
        transferValidator.checkApply(employee);
        Long newDepartmentId = resolveDepartment(req.newDepartmentId());
        Long newPositionId = resolvePosition(req.newPositionId());
        LocalDate effectiveDate = factory.requireDate(req.effectiveDate());
        PersonnelTransferEntity slip = factory.transfer(req, employee.getId(),
                newDepartmentId, newPositionId, effectiveDate);
        transferValidator.checkTargetChanged(employee, newDepartmentId, newPositionId);
        transferValidator.checkEffectiveDate(employee, effectiveDate);
        slip.setOldDepartmentId(employee.getDepartmentId());
        slip.setOldPositionId(employee.getPositionId());
        slip.setOldJobLevelId(employee.getJobLevelId());
        transferMapper.insert(slip);
        slip.setTaskNumber(String.format(PersonnelFlowTexts.TASK_NUMBER_TEMPLATE, slip.getId()));
        transferMapper.updateById(slip);
        if (Boolean.TRUE.equals(req.submitApproval())) {
            slip.setApprovalFormId(approvalWriter.create(ApprovalTypeEnum.TRANSFER_JOB.code(),
                    employee.getId(), req.approverUserIds(),
                    String.format(PersonnelFlowTexts.APPROVAL_REASON_TRANSFER,
                            OaTexts.text(employee.getEmpName()),
                            TransferTaskTypeEnum.textOf(slip.getTaskType()),
                            OaTime.DATE.format(effectiveDate)),
                    OaTime.DATE.format(effectiveDate)));
            transferMapper.updateById(slip);
        }
        flowWriter.history(employee.getId(), String.format(PersonnelFlowTexts.HISTORY_TRANSFER_APPLY,
                OaTexts.text(employee.getEmpName()), TransferTaskTypeEnum.textOf(slip.getTaskType()),
                OaTime.DATE.format(effectiveDate)), null);
        return toView(slip, employee);
    }

    /** 确认生效: 待生效单 → 写回主档 (仅覆盖单上非空的部门/岗位), 单据置已生效; 任职段收口开新段 */
    @Transactional
    public TransferView confirm(PersonnelIdRequest req) {
        PersonnelTransferEntity slip = PersonnelErrorCode.TRANSFER_NOT_FOUND.require(
                transferMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        transferValidator.checkConfirmable(slip);
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeMapper.selectById(slip.getEmployeeId()));
        if (slip.getNewDepartmentId() != null) {
            employee.setDepartmentId(slip.getNewDepartmentId());
        }
        if (slip.getNewPositionId() != null) {
            employee.setPositionId(slip.getNewPositionId());
        }
        if (slip.getNewJobLevelId() != null) {
            employee.setJobLevelId(slip.getNewJobLevelId());
        }
        employeeMapper.updateById(employee);
        // 刀2 联动 (2026-11-01): 岗位写回后按新岗位换绑角色 (设计点 2; 无映射保持现状不动)
        accountLinkService.syncPostChanged(employee.getSysUserId(), employee.getId(),
                slip.getNewPositionId(), String.format(
                        PersonnelConstants.POST_ROLE_SOURCE_TRANSFER, slip.getTaskNumber()));
        slip.setStatus(PersonnelConstants.TRANSFER_EFFECTIVE);
        slip.setActivatedAt(OaTime.now());
        transferMapper.updateById(slip);
        flowWriter.closeOpenCareer(employee.getId(), slip.getEffectiveDate());
        flowWriter.openCareer(employee, PersonnelConstants.CAREER_TRANSFER, slip.getEffectiveDate(),
                slip.getChangeReason());
        flowWriter.history(employee.getId(), transferContent(slip, employee), null);
        return toView(slip, employee);
    }

    /** 撤销异动: 已撤销再撤幂等返回; 已生效不可撤 (PER-1049) */
    @Transactional
    public TransferView cancel(TransferCancelRequest req) {
        PersonnelTransferEntity slip = PersonnelErrorCode.TRANSFER_NOT_FOUND.require(
                transferMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        transferValidator.checkCancellable(slip);
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeMapper.selectById(slip.getEmployeeId()));
        if (slip.getStatus() == PersonnelConstants.TRANSFER_CANCELLED) {
            return toView(slip, employee);
        }
        slip.setStatus(PersonnelConstants.TRANSFER_CANCELLED);
        slip.setCancelledAt(OaTime.now());
        slip.setCancelReason(OaTexts.hasText(req.reason())
                ? OaTexts.trim(req.reason()) : PersonnelFlowTexts.DEFAULT_CANCEL_REASON);
        transferMapper.updateById(slip);
        flowWriter.history(slip.getEmployeeId(), String.format(PersonnelFlowTexts.HISTORY_TRANSFER_CANCEL,
                OaTexts.text(employee.getEmpName()),
                TransferTaskTypeEnum.textOf(slip.getTaskType())), null);
        return toView(slip, employee);
    }

    /** 批量删除异动单: 已生效单也删 (原站 batch delete 口径), 逐条容错 */
    @Transactional
    public FlowBatchResultView batchDelete(BatchIdsRequest req) {
        List<String> errors = new ArrayList<>();
        int success = 0;
        for (String rawId : req.ids()) {
            Long id = OrgIdUtils.parseOrNull(rawId);
            if (id == null || transferMapper.selectById(id) == null) {
                errors.add(String.format(PersonnelFlowTexts.BATCH_ROW_FAILED, OaTexts.text(rawId),
                        PersonnelErrorCode.TRANSFER_NOT_FOUND.message()));
                continue;
            }
            transferMapper.deleteById(id);
            success++;
        }
        return new FlowBatchResultView(success, errors.size(), errors,
                PersonnelFlowTexts.TIP_BATCH_DELETE);
    }

    /** 异动正文 (中文句现拼, 维名映射单源) */
    private String transferContent(PersonnelTransferEntity slip, PersonnelEmployeeEntity employee) {
        Map<Long, String> departments = queryService.departmentNames();
        Map<Long, String> positions = queryService.positionNames();
        return PersonnelFlowMapping.transferContent(slip, employee.getEmpName(), departments, positions);
    }

    /** 单据视图组装 (维名走读服务单源映射) */
    private TransferView toView(PersonnelTransferEntity slip, PersonnelEmployeeEntity employee) {
        return queryService.toTransferView(slip, employee,
                queryService.departmentNames(), queryService.positionNames());
    }

    /** 部门引用解析: 未传 = 不改; 传了非法值 = PER-1010 (口径同员工 save) */
    private Long resolveDepartment(String rawId) {
        if (!OaTexts.hasText(rawId)) {
            return null;
        }
        Long id = OrgIdUtils.parseOrNull(rawId);
        transferValidator.checkDepartmentRef(id);
        return id;
    }

    /** 岗位引用解析 (同 PER-1011 口径) */
    private Long resolvePosition(String rawId) {
        if (!OaTexts.hasText(rawId)) {
            return null;
        }
        Long id = OrgIdUtils.parseOrNull(rawId);
        transferValidator.checkPositionRef(id);
        return id;
    }
}
