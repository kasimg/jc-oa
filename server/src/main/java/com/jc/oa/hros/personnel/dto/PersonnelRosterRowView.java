package com.jc.oa.hros.personnel.dto;

/**
 * 花名册行视图 —— 原站实测 27 键形状 (14 选中列 + 13 固定元数据键)。
 * 字典列出 {id,name} 包装, 试用期出三元组, 空值沿用原站 ""/null 混用口径。
 */
public record PersonnelRosterRowView(
        String id,
        String employeeId,
        String empName,
        String empNo,
        String mobile,
        String headImgUrl,
        Long depId,
        PersonnelDictView depName,
        String depName1,
        String depName2,
        String depName3,
        PersonnelDictView jobTitleName,
        PersonnelDictView workStatus,
        PersonnelDictView workType,
        PersonnelProbationView probation,
        String hireDate,
        String leaveDate,
        String leaveTypeText,
        String leaveReasonText,
        PersonnelDictView credentialsType,
        String credentialsNo,
        boolean isBoundArchive,
        boolean isBoundWechat,
        boolean isIncorrect,
        boolean isSecrecy,
        String updateById,
        String updateDt) {
}
