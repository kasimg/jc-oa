package com.jc.oa.hros.personnel.dto;

/** 已关闭分组视图 (原站 closed_groups 四键形状; 一期仅「与本公司员工关系」组 13)。 */
public record PersonnelClosedGroupView(int groupId, String groupTitle, String groupDesc,
        boolean isUsed) {
}
