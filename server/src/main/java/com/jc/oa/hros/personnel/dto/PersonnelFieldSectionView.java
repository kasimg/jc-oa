package com.jc.oa.hros.personnel.dto;

import java.util.List;

/** 字段 section 视图 ({section, sectionName, groups})。 */
public record PersonnelFieldSectionView(String section, String sectionName,
        List<PersonnelFieldGroupView> groups) {
}
