package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.dto.PersonnelEducationRowView;
import com.jc.oa.hros.personnel.dto.PersonnelEducationSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelEmergencyRowView;
import com.jc.oa.hros.personnel.dto.PersonnelEmergencySaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelFamilyRowView;
import com.jc.oa.hros.personnel.dto.PersonnelFamilySaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelWorkExpRowView;
import com.jc.oa.hros.personnel.dto.PersonnelWorkExpSaveRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmpEducationEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpEmergencyEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFamilyEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpWorkExpEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.factory.PersonnelDetailFactory;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpEducationMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpEmergencyMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFamilyMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpWorkExpMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelDetailMapping;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工多行明细写服务 (教育/工作经历/紧急联系人/家庭成员): id 空 = 新增 (排序位取现有行数),
 * 有 id = 全量编辑 (空值显式清空, 且行必须属于该员工)。删除为逻辑删, 归属不符按查无处理。
 */
@Service
@RequiredArgsConstructor
public class PersonnelChildRowWriteService {

    private final PersonnelEmployeeQueryService employeeQueryService;
    private final PersonnelDetailFactory factory;
    private final PersonnelEmpEducationMapper educationMapper;
    private final PersonnelEmpWorkExpMapper workExpMapper;
    private final PersonnelEmpEmergencyMapper emergencyMapper;
    private final PersonnelEmpFamilyMapper familyMapper;

    @Transactional
    public PersonnelEducationRowView saveEducation(PersonnelEducationSaveRequest req) {
        Long employeeId = requireEmployee(req.employeeId());
        Long id = OrgIdUtils.parseOrNull(req.id());
        if (id == null) {
            PersonnelEmpEducationEntity row = factory.education(req, employeeId,
                    nextSort(educationCount(employeeId)));
            educationMapper.insert(row);
            return PersonnelDetailMapping.educationRow(educationMapper.selectById(row.getId()));
        }
        PersonnelEmpEducationEntity existing = requireEducation(id, employeeId);
        PersonnelEmpEducationEntity row = factory.education(req, employeeId, existing.getSortNo());
        educationMapper.update(factory.educationAuditRow(),
                Wrappers.<PersonnelEmpEducationEntity>lambdaUpdate()
                        .eq(PersonnelEmpEducationEntity::getId, id)
                        .set(PersonnelEmpEducationEntity::getSchool, row.getSchool())
                        .set(PersonnelEmpEducationEntity::getEducation, row.getEducation())
                        .set(PersonnelEmpEducationEntity::getEnrollmentDate, row.getEnrollmentDate())
                        .set(PersonnelEmpEducationEntity::getGraduationDate, row.getGraduationDate())
                        .set(PersonnelEmpEducationEntity::getMajor, row.getMajor())
                        .set(PersonnelEmpEducationEntity::getDegree, row.getDegree()));
        return PersonnelDetailMapping.educationRow(educationMapper.selectById(id));
    }

    @Transactional
    public PersonnelWorkExpRowView saveWorkExp(PersonnelWorkExpSaveRequest req) {
        Long employeeId = requireEmployee(req.employeeId());
        Long id = OrgIdUtils.parseOrNull(req.id());
        if (id == null) {
            PersonnelEmpWorkExpEntity row = factory.workExp(req, employeeId,
                    nextSort(workExpCount(employeeId)));
            workExpMapper.insert(row);
            return PersonnelDetailMapping.workExpRow(workExpMapper.selectById(row.getId()));
        }
        PersonnelEmpWorkExpEntity existing = requireWorkExp(id, employeeId);
        PersonnelEmpWorkExpEntity row = factory.workExp(req, employeeId, existing.getSortNo());
        workExpMapper.update(factory.workExpAuditRow(),
                Wrappers.<PersonnelEmpWorkExpEntity>lambdaUpdate()
                        .eq(PersonnelEmpWorkExpEntity::getId, id)
                        .set(PersonnelEmpWorkExpEntity::getCompanyName, row.getCompanyName())
                        .set(PersonnelEmpWorkExpEntity::getDepartmentName, row.getDepartmentName())
                        .set(PersonnelEmpWorkExpEntity::getPositionName, row.getPositionName())
                        .set(PersonnelEmpWorkExpEntity::getStartDate, row.getStartDate())
                        .set(PersonnelEmpWorkExpEntity::getEndDate, row.getEndDate())
                        .set(PersonnelEmpWorkExpEntity::getWorkDesc, row.getWorkDesc()));
        return PersonnelDetailMapping.workExpRow(workExpMapper.selectById(id));
    }

    @Transactional
    public PersonnelEmergencyRowView saveEmergency(PersonnelEmergencySaveRequest req) {
        Long employeeId = requireEmployee(req.employeeId());
        Long id = OrgIdUtils.parseOrNull(req.id());
        if (id == null) {
            PersonnelEmpEmergencyEntity row = factory.emergency(req, employeeId,
                    nextSort(emergencyCount(employeeId)));
            emergencyMapper.insert(row);
            return PersonnelDetailMapping.emergencyRow(emergencyMapper.selectById(row.getId()));
        }
        PersonnelEmpEmergencyEntity existing = requireEmergency(id, employeeId);
        PersonnelEmpEmergencyEntity row = factory.emergency(req, employeeId, existing.getSortNo());
        emergencyMapper.update(factory.emergencyAuditRow(),
                emergencyUpdate(id, row));
        return PersonnelDetailMapping.emergencyRow(emergencyMapper.selectById(id));
    }

    @Transactional
    public PersonnelFamilyRowView saveFamily(PersonnelFamilySaveRequest req) {
        Long employeeId = requireEmployee(req.employeeId());
        Long id = OrgIdUtils.parseOrNull(req.id());
        if (id == null) {
            PersonnelEmpFamilyEntity row = factory.family(req, employeeId,
                    nextSort(familyCount(employeeId)));
            familyMapper.insert(row);
            return PersonnelDetailMapping.familyRow(familyMapper.selectById(row.getId()));
        }
        PersonnelEmpFamilyEntity existing = requireFamily(id, employeeId);
        PersonnelEmpFamilyEntity row = factory.family(req, employeeId, existing.getSortNo());
        familyMapper.update(factory.familyAuditRow(), familyUpdate(id, row));
        return PersonnelDetailMapping.familyRow(familyMapper.selectById(id));
    }

    @Transactional
    public void deleteEducation(String rawId) {
        PersonnelEmpEducationEntity row = requireEducation(OrgIdUtils.parseOrNull(rawId), null);
        educationMapper.deleteById(row.getId());
    }

    @Transactional
    public void deleteWorkExp(String rawId) {
        PersonnelEmpWorkExpEntity row = requireWorkExp(OrgIdUtils.parseOrNull(rawId), null);
        workExpMapper.deleteById(row.getId());
    }

    @Transactional
    public void deleteEmergency(String rawId) {
        PersonnelEmpEmergencyEntity row = requireEmergency(OrgIdUtils.parseOrNull(rawId), null);
        emergencyMapper.deleteById(row.getId());
    }

    @Transactional
    public void deleteFamily(String rawId) {
        PersonnelEmpFamilyEntity row = requireFamily(OrgIdUtils.parseOrNull(rawId), null);
        familyMapper.deleteById(row.getId());
    }

    private LambdaUpdateWrapper<PersonnelEmpEmergencyEntity> emergencyUpdate(Long id,
            PersonnelEmpEmergencyEntity row) {
        return Wrappers.<PersonnelEmpEmergencyEntity>lambdaUpdate()
                .eq(PersonnelEmpEmergencyEntity::getId, id)
                .set(PersonnelEmpEmergencyEntity::getContactName, row.getContactName())
                .set(PersonnelEmpEmergencyEntity::getRelationship, row.getRelationship())
                .set(PersonnelEmpEmergencyEntity::getMobile, row.getMobile())
                .set(PersonnelEmpEmergencyEntity::getAddress, row.getAddress())
                .set(PersonnelEmpEmergencyEntity::getIsPrimary, row.getIsPrimary());
    }

    private LambdaUpdateWrapper<PersonnelEmpFamilyEntity> familyUpdate(Long id,
            PersonnelEmpFamilyEntity row) {
        return Wrappers.<PersonnelEmpFamilyEntity>lambdaUpdate()
                .eq(PersonnelEmpFamilyEntity::getId, id)
                .set(PersonnelEmpFamilyEntity::getMemberName, row.getMemberName())
                .set(PersonnelEmpFamilyEntity::getRelationship, row.getRelationship())
                .set(PersonnelEmpFamilyEntity::getMobile, row.getMobile())
                .set(PersonnelEmpFamilyEntity::getAddress, row.getAddress())
                .set(PersonnelEmpFamilyEntity::getBirthdayMonth, row.getBirthdayMonth())
                .set(PersonnelEmpFamilyEntity::getCompany, row.getCompany())
                .set(PersonnelEmpFamilyEntity::getJobTitle, row.getJobTitle());
    }

    /** 员工存在性 (明细行必须挂在未删员工下) */
    private Long requireEmployee(String rawId) {
        Long id = OrgIdUtils.parseOrNull(rawId);
        PersonnelEmployeeEntity employee = employeeQueryService.findOrNull(id);
        return PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(employee).getId();
    }

    private int nextSort(long count) {
        return (int) count;
    }

    private long educationCount(Long employeeId) {
        return educationMapper.selectCount(Wrappers.<PersonnelEmpEducationEntity>lambdaQuery()
                .eq(PersonnelEmpEducationEntity::getEmployeeId, employeeId));
    }

    private long workExpCount(Long employeeId) {
        return workExpMapper.selectCount(Wrappers.<PersonnelEmpWorkExpEntity>lambdaQuery()
                .eq(PersonnelEmpWorkExpEntity::getEmployeeId, employeeId));
    }

    private long emergencyCount(Long employeeId) {
        return emergencyMapper.selectCount(Wrappers.<PersonnelEmpEmergencyEntity>lambdaQuery()
                .eq(PersonnelEmpEmergencyEntity::getEmployeeId, employeeId));
    }

    private long familyCount(Long employeeId) {
        return familyMapper.selectCount(Wrappers.<PersonnelEmpFamilyEntity>lambdaQuery()
                .eq(PersonnelEmpFamilyEntity::getEmployeeId, employeeId));
    }

    private PersonnelEmpEducationEntity requireEducation(Long id, Long employeeId) {
        PersonnelEmpEducationEntity row = id == null ? null : educationMapper.selectById(id);
        return PersonnelErrorCode.CHILD_ROW_NOT_FOUND.require(owned(row, employeeId,
                PersonnelEmpEducationEntity::getEmployeeId));
    }

    private PersonnelEmpWorkExpEntity requireWorkExp(Long id, Long employeeId) {
        PersonnelEmpWorkExpEntity row = id == null ? null : workExpMapper.selectById(id);
        return PersonnelErrorCode.CHILD_ROW_NOT_FOUND.require(owned(row, employeeId,
                PersonnelEmpWorkExpEntity::getEmployeeId));
    }

    private PersonnelEmpEmergencyEntity requireEmergency(Long id, Long employeeId) {
        PersonnelEmpEmergencyEntity row = id == null ? null : emergencyMapper.selectById(id);
        return PersonnelErrorCode.CHILD_ROW_NOT_FOUND.require(owned(row, employeeId,
                PersonnelEmpEmergencyEntity::getEmployeeId));
    }

    private PersonnelEmpFamilyEntity requireFamily(Long id, Long employeeId) {
        PersonnelEmpFamilyEntity row = id == null ? null : familyMapper.selectById(id);
        return PersonnelErrorCode.CHILD_ROW_NOT_FOUND.require(owned(row, employeeId,
                PersonnelEmpFamilyEntity::getEmployeeId));
    }

    /** 归属闸: employeeId 为 null = 删除场景不校验归属, 非 null 时行必须属于该员工 */
    private static <T> T owned(T row, Long employeeId, Function<T, Long> owner) {
        if (row == null) {
            return null;
        }
        return employeeId == null || employeeId.equals(owner.apply(row)) ? row : null;
    }
}
