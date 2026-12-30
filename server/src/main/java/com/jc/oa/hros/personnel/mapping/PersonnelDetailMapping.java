package com.jc.oa.hros.personnel.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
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
import com.jc.oa.hros.personnel.enums.AttachmentBizTypeEnum;
import com.jc.oa.hros.personnel.enums.DegreeEnum;
import com.jc.oa.hros.personnel.enums.EducationEnum;
import com.jc.oa.hros.personnel.enums.RelationshipEnum;
import java.time.LocalDate;
import java.util.List;

/** 员工明细行读映射单源 (纯函数 entity→view; 空值折空串, 日期出 ISO 串)。 */
public final class PersonnelDetailMapping {

    private PersonnelDetailMapping() {
    }

    public static PersonnelEducationRowView educationRow(PersonnelEmpEducationEntity e) {
        return new PersonnelEducationRowView(e.getId(), OaTexts.text(e.getSchool()),
                e.getEducation(), EducationEnum.textOf(e.getEducation()),
                date(e.getEnrollmentDate()), date(e.getGraduationDate()),
                OaTexts.text(e.getMajor()), e.getDegree(), DegreeEnum.textOf(e.getDegree()));
    }

    public static PersonnelWorkExpRowView workExpRow(PersonnelEmpWorkExpEntity e) {
        return new PersonnelWorkExpRowView(e.getId(), OaTexts.text(e.getCompanyName()),
                OaTexts.text(e.getDepartmentName()), OaTexts.text(e.getPositionName()),
                date(e.getStartDate()), date(e.getEndDate()), OaTexts.text(e.getWorkDesc()));
    }

    public static PersonnelEmergencyRowView emergencyRow(PersonnelEmpEmergencyEntity e) {
        return new PersonnelEmergencyRowView(e.getId(), OaTexts.text(e.getContactName()),
                e.getRelationship(), RelationshipEnum.textOf(e.getRelationship()),
                OaTexts.text(e.getMobile()), OaTexts.text(e.getAddress()), e.getIsPrimary());
    }

    public static PersonnelFamilyRowView familyRow(PersonnelEmpFamilyEntity e) {
        return new PersonnelFamilyRowView(e.getId(), OaTexts.text(e.getMemberName()),
                e.getRelationship(), RelationshipEnum.textOf(e.getRelationship()),
                OaTexts.text(e.getMobile()), OaTexts.text(e.getAddress()),
                OaTexts.text(e.getBirthdayMonth()), OaTexts.text(e.getCompany()),
                OaTexts.text(e.getJobTitle()));
    }

    public static PersonnelAttachmentView attachmentView(PersonnelEmpAttachmentEntity e) {
        return new PersonnelAttachmentView(e.getId(), e.getOwnerType(), e.getOwnerId(),
                e.getBizType(), AttachmentBizTypeEnum.textOf(e.getBizType()),
                OaTexts.text(e.getFileName()), OaTexts.text(e.getStoredPath()),
                OaTexts.text(e.getContentType()), e.getFileSize());
    }

    /** 子表为空时按 V142 约定用 ov_* 单值列合成教育经历兜底行 (无院校 = 不出行) */
    public static List<PersonnelEducationRowView> fallbackEducations(PersonnelEmployeeEntity e) {
        if (!OaTexts.hasText(e.getOvSchool())) {
            return List.of();
        }
        return List.of(new PersonnelEducationRowView(null, OaTexts.text(e.getOvSchool()),
                e.getOvEducation(), EducationEnum.textOf(e.getOvEducation()),
                date(e.getOvEnrollmentDt()), date(e.getOvGraduationDt()),
                OaTexts.text(e.getOvProfession()), e.getOvDegree(),
                DegreeEnum.textOf(e.getOvDegree())));
    }

    /** 子表为空时用 ov_* 工作经历兜底 (无公司名 = 不出行) */
    public static List<PersonnelWorkExpRowView> fallbackWorkExps(PersonnelEmployeeEntity e) {
        if (!OaTexts.hasText(e.getOvWorkName())) {
            return List.of();
        }
        return List.of(new PersonnelWorkExpRowView(null, OaTexts.text(e.getOvWorkName()),
                OaConstants.EMPTY, OaConstants.EMPTY, OaConstants.EMPTY, OaConstants.EMPTY,
                OaTexts.text(e.getOvWorkDuty())));
    }

    private static String date(LocalDate value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE);
    }
}
