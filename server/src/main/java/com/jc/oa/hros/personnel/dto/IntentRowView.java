package com.jc.oa.hros.personnel.dto;

/** 待入职池行 (待入职 -1 / 放弃入职 -2 共用形状; giveUpDt 仅放弃行非空)。 */
public record IntentRowView(
        String id,
        String empName,
        String empNo,
        String mobile,
        Integer sex,
        String sexText,
        String hireDate,
        Integer workType,
        String workTypeText,
        Integer probationMonths,
        String departmentId,
        String departmentName,
        String positionId,
        String positionName,
        String remark,
        String giveUpDt,
        String addDt) {
}
