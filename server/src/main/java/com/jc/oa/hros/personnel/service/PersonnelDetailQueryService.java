package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.contract.dto.ContractRowView;
import com.jc.oa.hros.contract.service.ContractEmployeeRecordQuery;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.personnel.PersonnelDetailTexts;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.dto.EmployeeFullDetailView;
import com.jc.oa.hros.personnel.dto.LeaveView;
import com.jc.oa.hros.personnel.dto.PersonnelAgeView;
import com.jc.oa.hros.personnel.dto.PersonnelAttachmentView;
import com.jc.oa.hros.personnel.dto.PersonnelEducationRowView;
import com.jc.oa.hros.personnel.dto.PersonnelEmergencyRowView;
import com.jc.oa.hros.personnel.dto.PersonnelFamilyRowView;
import com.jc.oa.hros.personnel.dto.PersonnelWorkExpRowView;
import com.jc.oa.hros.personnel.entity.PersonnelEmpAttachmentEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpEducationEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpEmergencyEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFamilyEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpWorkExpEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.AttachmentOwnerEnum;
import com.jc.oa.hros.personnel.enums.EntrySourceEnum;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpAttachmentMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelAccountRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpEducationMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpEmergencyMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFamilyMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpWorkExpMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelDetailMapping;
import com.jc.oa.hros.personnel.service.PersonnelProfileQueryService.ProfileRefs;
import com.jc.oa.hros.personnel.util.PersonnelAgeUtils;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工详情整页读服务 (企微人事口径): 主档视图 + 组织引用名 + 五类多行明细 + 合同摘要 +
 * 流程标记一次装配。子表按 sort_no/id 升序; 教育/工作经历子表为空时用 ov_* 单值列兜底
 * (V142 迁移约定, 旧数据不丢展示)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelDetailQueryService {

    private final PersonnelEmployeeQueryService employeeQueryService;
    private final PersonnelProfileQueryService profileQueryService;
    private final ContractEmployeeRecordQuery contractRecordQuery;
    private final PersonnelEmpEducationMapper educationMapper;
    private final PersonnelEmpWorkExpMapper workExpMapper;
    private final PersonnelEmpEmergencyMapper emergencyMapper;
    private final PersonnelEmpFamilyMapper familyMapper;
    private final PersonnelEmpAttachmentMapper attachmentMapper;
    private final OrgDataScopeService dataScope;
    private final PersonnelAccountRefMapper accountRefMapper;

    public EmployeeFullDetailView fullDetail(Long id) {
        PersonnelEmployeeEntity e = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeQueryService.findOrNull(id));
        // 组织数据域闸 (governance §12): 不可见同折 PER-1001 防探测 (与 detail/档案块同口径)
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && !visible.contains(e.getId())) {
            throw PersonnelErrorCode.EMPLOYEE_NOT_FOUND.of();
        }
        ProfileRefs refs = profileQueryService.refsOf(e.getId());
        LeaveView latestLeave = employeeQueryService.latestLeaveOf(e.getId())
                .map(l -> employeeQueryService.toLeaveView(l, e.getEmpName())).orElse(null);
        Long pendingTransferId = employeeQueryService.pendingTransferOf(e.getId());
        List<PersonnelEmpWorkExpEntity> workExpRows = workExpEntities(e.getId());
        return new EmployeeFullDetailView(employeeQueryService.toView(e),
                refs.jobPositionName(), refs.jobLevelName(), refs.jobCategoryName(),
                refs.workPlaceName(), refs.leaderName(), OaTexts.text(e.getContractCompanyName()),
                OaTexts.text(e.getAccount()), OaTexts.text(e.getSeatNo()),
                boundUsername(e.getSysUserId()), e.getSysUserId(),
                e.getEntrySource(), EntrySourceEnum.textOf(e.getEntrySource()),
                educations(e), workExps(e, workExpRows), emergencies(e.getId()), families(e.getId()),
                attachments(e.getId()), contracts(e.getId()), latestLeave,
                pendingTransferId != null, pendingTransferId, ages(e, workExpRows));
    }

    /** 工龄/司龄装配: 在职按今天; 已离职定格到最近已确认离职单离职日 (无单回落今天) */
    private PersonnelAgeView ages(PersonnelEmployeeEntity e,
            List<PersonnelEmpWorkExpEntity> workExpRows) {
        LocalDate today = OaTime.today();
        LocalDate refDate = referenceDate(e, today);
        LocalDate earliest = PersonnelAgeUtils.earliestStart(
                workExpRows.stream().map(PersonnelEmpWorkExpEntity::getStartDate).toList(), today);
        LocalDate serviceStart = earliest != null ? earliest : e.getFirstWorkDate();
        String workAgeAuto = PersonnelAgeUtils.format(e.getHireDate(), refDate);
        String serviceAgeAuto = PersonnelAgeUtils.format(serviceStart, refDate);
        String workManual = OaTexts.blankToNull(e.getWorkAgeManual());
        String serviceManual = OaTexts.blankToNull(e.getServiceAgeManual());
        return new PersonnelAgeView(
                workManual != null ? workManual : workAgeAuto,
                serviceManual != null ? serviceManual : serviceAgeAuto,
                workAgeAuto, serviceAgeAuto, workManual != null, serviceManual != null);
    }

    private LocalDate referenceDate(PersonnelEmployeeEntity e, LocalDate today) {
        if (e.getWorkStatus() != null && e.getWorkStatus() == WorkStatusEnum.LEFT.code()) {
            LocalDate leaveDate = employeeQueryService.confirmedLeaveDateOf(e.getId());
            return leaveDate == null ? today : leaveDate;
        }
        return today;
    }

    /** 绑定账号显示名 (未绑定/账号已删折 null; 2026-11-01 F8) */
    private String boundUsername(Long sysUserId) {
        return sysUserId == null ? null : accountRefMapper.findUsernameById(sysUserId);
    }

    private List<PersonnelEducationRowView> educations(PersonnelEmployeeEntity e) {
        List<PersonnelEducationRowView> rows = educationMapper.selectList(
                        Wrappers.<PersonnelEmpEducationEntity>lambdaQuery()
                                .eq(PersonnelEmpEducationEntity::getEmployeeId, e.getId())
                                .orderByAsc(PersonnelEmpEducationEntity::getSortNo)
                                .orderByAsc(PersonnelEmpEducationEntity::getId))
                .stream().map(PersonnelDetailMapping::educationRow).toList();
        return rows.isEmpty() ? PersonnelDetailMapping.fallbackEducations(e) : rows;
    }

    private List<PersonnelEmpWorkExpEntity> workExpEntities(Long employeeId) {
        return workExpMapper.selectList(Wrappers.<PersonnelEmpWorkExpEntity>lambdaQuery()
                .eq(PersonnelEmpWorkExpEntity::getEmployeeId, employeeId)
                .orderByAsc(PersonnelEmpWorkExpEntity::getSortNo)
                .orderByAsc(PersonnelEmpWorkExpEntity::getId));
    }

    private List<PersonnelWorkExpRowView> workExps(PersonnelEmployeeEntity e,
            List<PersonnelEmpWorkExpEntity> entities) {
        List<PersonnelWorkExpRowView> rows = entities.stream()
                .map(PersonnelDetailMapping::workExpRow).toList();
        return rows.isEmpty() ? PersonnelDetailMapping.fallbackWorkExps(e) : rows;
    }

    private List<PersonnelEmergencyRowView> emergencies(Long employeeId) {
        return emergencyMapper.selectList(Wrappers.<PersonnelEmpEmergencyEntity>lambdaQuery()
                        .eq(PersonnelEmpEmergencyEntity::getEmployeeId, employeeId)
                        .orderByAsc(PersonnelEmpEmergencyEntity::getSortNo)
                        .orderByAsc(PersonnelEmpEmergencyEntity::getId))
                .stream().map(PersonnelDetailMapping::emergencyRow).toList();
    }

    private List<PersonnelFamilyRowView> families(Long employeeId) {
        return familyMapper.selectList(Wrappers.<PersonnelEmpFamilyEntity>lambdaQuery()
                        .eq(PersonnelEmpFamilyEntity::getEmployeeId, employeeId)
                        .orderByAsc(PersonnelEmpFamilyEntity::getSortNo)
                        .orderByAsc(PersonnelEmpFamilyEntity::getId))
                .stream().map(PersonnelDetailMapping::familyRow).toList();
    }

    private List<PersonnelAttachmentView> attachments(Long employeeId) {
        return attachmentMapper.selectList(Wrappers.<PersonnelEmpAttachmentEntity>lambdaQuery()
                        .eq(PersonnelEmpAttachmentEntity::getOwnerType,
                                AttachmentOwnerEnum.EMPLOYEE.code())
                        .eq(PersonnelEmpAttachmentEntity::getOwnerId, employeeId)
                        .orderByAsc(PersonnelEmpAttachmentEntity::getSortNo)
                        .orderByAsc(PersonnelEmpAttachmentEntity::getId))
                .stream().map(PersonnelDetailMapping::attachmentView).toList();
    }

    private List<ContractRowView> contracts(Long employeeId) {
        return contractRecordQuery.recordsOf(employeeId, PersonnelDetailTexts.DETAIL_CONTRACT_LIMIT);
    }
}
