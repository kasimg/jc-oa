package com.jc.oa.hros.personnel.dto;

/** 家庭成员行。 */
public record PersonnelFamilyRowView(
        Long id,
        String memberName,
        Integer relationship,
        String relationshipText,
        String mobile,
        String address,
        String birthdayMonth,
        String company,
        String jobTitle) {
}
