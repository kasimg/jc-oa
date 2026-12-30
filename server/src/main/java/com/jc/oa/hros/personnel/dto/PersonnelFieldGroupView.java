package com.jc.oa.hros.personnel.dto;

import java.util.List;

/** 字段分组视图 (group_title + fields; 组 0 为展示/派生字段)。 */
public record PersonnelFieldGroupView(int groupId, String groupTitle, String groupDesc,
        boolean isUsed, List<PersonnelFieldView> fields) {
}
