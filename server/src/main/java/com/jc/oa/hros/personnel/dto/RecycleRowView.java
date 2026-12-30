package com.jc.oa.hros.personnel.dto;

/** 回收站行 (原站 15 键口径: 状态/用工是裸码, deleteDt 出毫秒时间戳)。 */
public record RecycleRowView(
        long id,
        long employeeId,
        String empName,
        String mobile,
        String email,
        Long depId,
        String depName,
        String jobTitleName,
        String hireDate,
        Integer workStatus,
        Integer workType,
        long deleteDt,
        Long openUserId,
        String openid,
        String weworkUserId) {
}
