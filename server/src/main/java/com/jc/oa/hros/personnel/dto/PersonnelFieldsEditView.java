package com.jc.oa.hros.personnel.dto;

import java.util.List;

/** 编辑表单字段视图 (edit_groups 三组 + closed_groups 一组)。 */
public record PersonnelFieldsEditView(List<PersonnelFieldGroupView> editGroups,
        List<PersonnelClosedGroupView> closedGroups) {
}
