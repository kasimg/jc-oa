package com.jc.oa.hros.personnel.dto;

/** 紧急联系人行。 */
public record PersonnelEmergencyRowView(
        Long id,
        String contactName,
        Integer relationship,
        String relationshipText,
        String mobile,
        String address,
        Boolean isPrimary) {
}
