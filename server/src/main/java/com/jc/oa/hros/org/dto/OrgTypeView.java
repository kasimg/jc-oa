package com.jc.oa.hros.org.dto;

/** GET /api/org/org-types 行视图 (13 预置类只读字典; 翻案依据 org.md §7.2)。 */
public record OrgTypeView(
        Long id,
        Integer typeKey,
        String name,
        Integer sort,
        Boolean isDefault,
        Boolean isUsed) {
}
