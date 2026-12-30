package com.jc.oa.hros.personnel.dto;

import java.util.List;

/** 列头读视图 ({systemFields,customFields,selectedFields}; selected 为完整对象数组, 顺序即列顺序)。 */
public record PersonnelListHeaderView(List<PersonnelListHeaderFieldView> systemFields,
        List<PersonnelListHeaderFieldView> customFields,
        List<PersonnelListHeaderFieldView> selectedFields) {
}
