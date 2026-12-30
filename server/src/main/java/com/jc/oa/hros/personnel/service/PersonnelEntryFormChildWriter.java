package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelEntryFormTexts;
import com.jc.oa.hros.personnel.entity.PersonnelEmpEducationEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpEmergencyEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFamilyEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpWorkExpEntity;
import com.jc.oa.hros.personnel.enums.RelationshipEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpEducationMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpEmergencyMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFamilyMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpWorkExpMapper;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BLOCK_EDUCATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BLOCK_EMERGENCY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BLOCK_FAMILY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BLOCK_WORK;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CONTACT_ADDRESS;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CONTACT_IS_PRIMARY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CONTACT_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CONTACT_PHONE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CONTACT_RELATIONSHIP;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.EDUCATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ENROLLMENT_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.GRADUATION_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.PROFESSION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.REFEREE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.REFEREE_TEL;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.RELATIVE_BIRTHDAY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.RELATIVE_COMPANY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.RELATIVE_JOB_TITLE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.RELATIVE_MOBILE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.RELATIVE_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.RELATIVE_RELATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SCHOOL;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_DUTY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_END_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_LEAVE_REASON;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_REMARK;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_START_DT;

/**
 * 入职登记表子表回写 (教育/工作经历/紧急联系人/家庭成员):
 * 仅在员工对应子表尚无行时写入, 不覆盖 HR 已录档案; 多行按提交序落 sort_no。
 * 字段映射: 毕业专业→major、工作职务→position_name、离职原因/证明人/备注拼进 work_desc、
 * 关系文案→RelationshipEnum 码; 家庭成员工作单位/任职职位/出生年月、紧急联系人是否主要联系人一并落库。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class PersonnelEntryFormChildWriter {

    private final PersonnelEmpEducationMapper educationMapper;
    private final PersonnelEmpWorkExpMapper workExpMapper;
    private final PersonnelEmpEmergencyMapper emergencyMapper;
    private final PersonnelEmpFamilyMapper familyMapper;

    /** 提交时把四类多行段写入员工子表 (调用方事务内) */
    public void writeBack(Long employeeId, Map<String, List<Map<String, String>>> blockRows) {
        writeEducations(employeeId, blockRows.getOrDefault(BLOCK_EDUCATION, List.of()));
        writeWorkExps(employeeId, blockRows.getOrDefault(BLOCK_WORK, List.of()));
        writeEmergencies(employeeId, blockRows.getOrDefault(BLOCK_EMERGENCY, List.of()));
        writeFamilies(employeeId, blockRows.getOrDefault(BLOCK_FAMILY, List.of()));
    }

    private void writeEducations(Long employeeId, List<Map<String, String>> rows) {
        if (rows.isEmpty() || educationCount(employeeId) > 0) {
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            educationMapper.insert(education(employeeId, rows.get(i), i));
        }
    }

    private void writeWorkExps(Long employeeId, List<Map<String, String>> rows) {
        if (rows.isEmpty() || workExpCount(employeeId) > 0) {
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            workExpMapper.insert(workExp(employeeId, rows.get(i), i));
        }
    }

    private void writeEmergencies(Long employeeId, List<Map<String, String>> rows) {
        if (rows.isEmpty() || emergencyCount(employeeId) > 0) {
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            emergencyMapper.insert(emergency(employeeId, rows.get(i), i));
        }
    }

    private void writeFamilies(Long employeeId, List<Map<String, String>> rows) {
        if (rows.isEmpty() || familyCount(employeeId) > 0) {
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            familyMapper.insert(family(employeeId, rows.get(i), i));
        }
    }

    private static PersonnelEmpEducationEntity education(Long employeeId,
            Map<String, String> row, int sortNo) {
        PersonnelEmpEducationEntity e = new PersonnelEmpEducationEntity();
        e.setEmployeeId(employeeId);
        e.setSchool(OaTexts.text(row.get(SCHOOL)));
        e.setEducation(OaTexts.intOr(row.get(EDUCATION), null));
        e.setEnrollmentDate(OaTime.parseDate(row.get(ENROLLMENT_DT)));
        e.setGraduationDate(OaTime.parseDate(row.get(GRADUATION_DT)));
        e.setMajor(OaTexts.blankToNull(row.get(PROFESSION)));
        e.setSortNo(sortNo);
        return e;
    }

    private static PersonnelEmpWorkExpEntity workExp(Long employeeId,
            Map<String, String> row, int sortNo) {
        PersonnelEmpWorkExpEntity e = new PersonnelEmpWorkExpEntity();
        e.setEmployeeId(employeeId);
        e.setCompanyName(OaTexts.text(row.get(WORK_NAME)));
        e.setPositionName(OaTexts.blankToNull(row.get(WORK_DUTY)));
        e.setStartDate(OaTime.parseDate(row.get(WORK_START_DT)));
        e.setEndDate(OaTime.parseDate(row.get(WORK_END_DT)));
        e.setWorkDesc(workDesc(row));
        e.setSortNo(sortNo);
        return e;
    }

    private static PersonnelEmpEmergencyEntity emergency(Long employeeId,
            Map<String, String> row, int sortNo) {
        PersonnelEmpEmergencyEntity e = new PersonnelEmpEmergencyEntity();
        e.setEmployeeId(employeeId);
        e.setContactName(OaTexts.text(row.get(CONTACT_NAME)));
        e.setRelationship(relationshipCode(row.get(CONTACT_RELATIONSHIP)));
        e.setMobile(OaTexts.blankToNull(row.get(CONTACT_PHONE)));
        e.setAddress(OaTexts.blankToNull(row.get(CONTACT_ADDRESS)));
        String primary = OaTexts.blankToNull(row.get(CONTACT_IS_PRIMARY));
        e.setIsPrimary(primary == null ? null : Boolean.valueOf(primary));
        e.setSortNo(sortNo);
        return e;
    }

    private static PersonnelEmpFamilyEntity family(Long employeeId,
            Map<String, String> row, int sortNo) {
        PersonnelEmpFamilyEntity e = new PersonnelEmpFamilyEntity();
        e.setEmployeeId(employeeId);
        e.setMemberName(OaTexts.text(row.get(RELATIVE_NAME)));
        e.setRelationship(relationshipCode(row.get(RELATIVE_RELATION)));
        e.setMobile(OaTexts.blankToNull(row.get(RELATIVE_MOBILE)));
        e.setBirthdayMonth(OaTexts.blankToNull(row.get(RELATIVE_BIRTHDAY)));
        e.setCompany(OaTexts.blankToNull(row.get(RELATIVE_COMPANY)));
        e.setJobTitle(OaTexts.blankToNull(row.get(RELATIVE_JOB_TITLE)));
        e.setSortNo(sortNo);
        return e;
    }

    /** 工作经历其余字段拼进 work_desc (超长截 500, 对齐 hros_emp_work_exp.work_desc 列宽) */
    private static String workDesc(Map<String, String> row) {
        StringBuilder sb = new StringBuilder();
        appendPart(sb, PersonnelEntryFormTexts.WORK_DESC_LEAVE_REASON, row.get(WORK_LEAVE_REASON));
        appendPart(sb, PersonnelEntryFormTexts.WORK_DESC_REFEREE, row.get(REFEREE));
        appendPart(sb, PersonnelEntryFormTexts.WORK_DESC_REFEREE_TEL, row.get(REFEREE_TEL));
        appendPart(sb, PersonnelEntryFormTexts.WORK_DESC_REMARK, row.get(WORK_REMARK));
        if (sb.length() == 0) {
            return null;
        }
        String text = sb.toString();
        return text.length() <= PersonnelEntryFormTexts.WORK_DESC_MAX ? text
                : text.substring(0, PersonnelEntryFormTexts.WORK_DESC_MAX);
    }

    private static void appendPart(StringBuilder sb, String label, String value) {
        if (!OaTexts.hasText(value)) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(PersonnelEntryFormTexts.WORK_DESC_PART_SEP);
        }
        sb.append(label).append(OaTexts.trim(value));
    }

    /** 表单关系文案 → RelationshipEnum 码; 非空未知文案归「其他」, 空串 null */
    private static Integer relationshipCode(String label) {
        String text = OaTexts.blankToNull(label);
        if (text == null) {
            return null;
        }
        for (RelationshipEnum value : RelationshipEnum.values()) {
            if (value.text().equals(text)) {
                return value.code();
            }
        }
        return RelationshipEnum.OTHER.code();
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
}