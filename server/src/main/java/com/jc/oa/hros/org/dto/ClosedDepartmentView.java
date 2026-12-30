package com.jc.oa.hros.org.dto;

import java.time.LocalDate;

/**
 * 历史组织回收站行视图 (GET /api/org/department/closed)。
 * 照 §7.1 list/closed 实测: 全字段 + updateById + hrName(操作人) + fullSupDepartmentName
 * (父链文本; 原站此时 sup_department_id 置 null, 本仓同样只出父链文本, 还原仍按 id 定位)。
 */
public record ClosedDepartmentView(
        Long id,
        String name,
        String serialNo,
        Integer category,
        String categoryName,
        Integer status,
        String statusText,
        String shortName,
        LocalDate openDate,
        LocalDate closeDate,
        String closeReason,
        String leaderName,
        String branchLeaderName,
        String fullSupDepartmentName,
        Long updateById,
        String hrName,
        Integer sort) {
}
