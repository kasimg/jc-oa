package com.jc.oa.hros.personnel.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.personnel.PersonnelDetailTexts;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.dto.PersonnelAttachmentSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelEducationSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelEmergencySaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelFamilySaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelWorkExpSaveRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmpAttachmentEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpEducationEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpEmergencyEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFamilyEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpWorkExpEntity;
import com.jc.oa.hros.personnel.enums.AttachmentBizTypeEnum;
import com.jc.oa.hros.personnel.enums.AttachmentOwnerEnum;
import com.jc.oa.hros.personnel.enums.DegreeEnum;
import com.jc.oa.hros.personnel.enums.EducationEnum;
import com.jc.oa.hros.personnel.enums.RelationshipEnum;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 人事详情多行明细的实体造行与值域闸 (红线 E20: new + set 住 factory/)。
 * 教育/工作经历/紧急联系人/家庭成员/附件五类; 日期解析复用主档 factory 闸。
 */
@Component
@RequiredArgsConstructor
public class PersonnelDetailFactory {

    private final PersonnelFactory baseFactory;

    public PersonnelEmpEducationEntity education(PersonnelEducationSaveRequest req, Long employeeId,
            int sortNo) {
        assertEducation(req.education());
        assertDegree(req.degree());
        LocalDate enrollment = baseFactory.optionalDate(req.enrollmentDate());
        LocalDate graduation = baseFactory.optionalDate(req.graduationDate());
        assertDateRange(enrollment, graduation);
        PersonnelEmpEducationEntity e = new PersonnelEmpEducationEntity();
        e.setEmployeeId(employeeId);
        e.setSchool(OaTexts.text(OaTexts.trim(req.school())));
        e.setEducation(req.education());
        e.setEnrollmentDate(enrollment);
        e.setGraduationDate(graduation);
        e.setMajor(OaTexts.blankToNull(req.major()));
        e.setDegree(req.degree());
        e.setSortNo(sortNo);
        return e;
    }

    public PersonnelEmpWorkExpEntity workExp(PersonnelWorkExpSaveRequest req, Long employeeId,
            int sortNo) {
        LocalDate start = baseFactory.optionalDate(req.startDate());
        LocalDate end = baseFactory.optionalDate(req.endDate());
        assertDateRange(start, end);
        PersonnelEmpWorkExpEntity e = new PersonnelEmpWorkExpEntity();
        e.setEmployeeId(employeeId);
        e.setCompanyName(OaTexts.text(OaTexts.trim(req.companyName())));
        e.setDepartmentName(OaTexts.blankToNull(req.departmentName()));
        e.setPositionName(OaTexts.blankToNull(req.positionName()));
        e.setStartDate(start);
        e.setEndDate(end);
        e.setWorkDesc(OaTexts.blankToNull(req.workDesc()));
        e.setSortNo(sortNo);
        return e;
    }

    public PersonnelEmpEmergencyEntity emergency(PersonnelEmergencySaveRequest req, Long employeeId,
            int sortNo) {
        assertRelationship(req.relationship());
        PersonnelEmpEmergencyEntity e = new PersonnelEmpEmergencyEntity();
        e.setEmployeeId(employeeId);
        e.setContactName(OaTexts.text(OaTexts.trim(req.contactName())));
        e.setRelationship(req.relationship());
        e.setMobile(OaTexts.blankToNull(req.mobile()));
        e.setAddress(OaTexts.blankToNull(req.address()));
        e.setIsPrimary(req.isPrimary());
        e.setSortNo(sortNo);
        return e;
    }

    public PersonnelEmpFamilyEntity family(PersonnelFamilySaveRequest req, Long employeeId,
            int sortNo) {
        assertRelationship(req.relationship());
        PersonnelEmpFamilyEntity e = new PersonnelEmpFamilyEntity();
        e.setEmployeeId(employeeId);
        e.setMemberName(OaTexts.text(OaTexts.trim(req.memberName())));
        e.setRelationship(req.relationship());
        e.setMobile(OaTexts.blankToNull(req.mobile()));
        e.setAddress(OaTexts.blankToNull(req.address()));
        e.setBirthdayMonth(OaTexts.blankToNull(req.birthdayMonth()));
        e.setCompany(OaTexts.blankToNull(req.company()));
        e.setJobTitle(OaTexts.blankToNull(req.jobTitle()));
        e.setSortNo(sortNo);
        return e;
    }

    public PersonnelEmpAttachmentEntity attachment(PersonnelAttachmentSaveRequest req,
            Long employeeId, int sortNo) {
        if (req.bizType() != null && AttachmentBizTypeEnum.ofCode(req.bizType()) == null) {
            throw PersonnelErrorCode.ATTACHMENT_TYPE_INVALID.of(req.bizType());
        }
        String path = OaTexts.text(OaTexts.trim(req.storedPath()));
        if (!path.startsWith(PersonnelDetailTexts.ATTACHMENT_PATH_PREFIX)) {
            throw PersonnelErrorCode.ATTACHMENT_PATH_INVALID.of();
        }
        PersonnelEmpAttachmentEntity e = new PersonnelEmpAttachmentEntity();
        e.setOwnerType(AttachmentOwnerEnum.EMPLOYEE.code());
        e.setOwnerId(employeeId);
        e.setBizType(req.bizType() == null
                ? AttachmentBizTypeEnum.OTHER.code() : req.bizType());
        e.setFileName(OaTexts.text(OaTexts.trim(req.fileName())));
        e.setStoredPath(path);
        e.setContentType(OaTexts.blankToNull(req.contentType()));
        e.setFileSize(req.fileSize() == null ? 0L : req.fileSize());
        e.setSortNo(sortNo);
        return e;
    }

    /** 教育经历全量编辑的审计填充载体 (业务列走 Wrapper 显式 set)。 */
    public PersonnelEmpEducationEntity educationAuditRow() {
        return new PersonnelEmpEducationEntity();
    }

    /** 工作经历全量编辑的审计填充载体。 */
    public PersonnelEmpWorkExpEntity workExpAuditRow() {
        return new PersonnelEmpWorkExpEntity();
    }

    /** 紧急联系人全量编辑的审计填充载体。 */
    public PersonnelEmpEmergencyEntity emergencyAuditRow() {
        return new PersonnelEmpEmergencyEntity();
    }

    /** 家庭成员全量编辑的审计填充载体。 */
    public PersonnelEmpFamilyEntity familyAuditRow() {
        return new PersonnelEmpFamilyEntity();
    }

    /** 学历码闸 (空 = 未填放行) */
    private void assertEducation(Integer education) {
        if (education != null && EducationEnum.ofCode(education) == null) {
            throw PersonnelErrorCode.EDUCATION_INVALID.of(education);
        }
    }

    /** 学位码闸 (空 = 未填放行) */
    private void assertDegree(Integer degree) {
        if (degree != null && DegreeEnum.ofCode(degree) == null) {
            throw PersonnelErrorCode.DEGREE_INVALID.of(degree);
        }
    }

    /** 关系码闸 (空 = 未填放行) */
    private void assertRelationship(Integer relationship) {
        if (relationship != null && RelationshipEnum.ofCode(relationship) == null) {
            throw PersonnelErrorCode.RELATIONSHIP_INVALID.of(relationship);
        }
    }

    /** 起止日期倒挂闸 (任一端为空不判) */
    private void assertDateRange(LocalDate start, LocalDate end) {
        if (start != null && end != null && end.isBefore(start)) {
            throw PersonnelErrorCode.DATE_RANGE_INVALID.of();
        }
    }
}
