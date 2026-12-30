package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.personnel.PersonnelExcelTexts;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.DepartmentRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.PositionRow;
import com.jc.oa.hros.personnel.util.PersonnelExcelCellUtils;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 导入用部门/岗位名称 → id 快照 (同名多行进重名集, 命中即该行失败)。 */
public final class PersonnelImportLookupSupport {

    private final Map<String, Long> departments = new LinkedHashMap<>();
    private final Map<String, Long> positions = new LinkedHashMap<>();
    private final Set<String> ambiguousDepartments = new LinkedHashSet<>();
    private final Set<String> ambiguousPositions = new LinkedHashSet<>();

    public PersonnelImportLookupSupport(List<DepartmentRow> departmentRows,
            List<PositionRow> positionRows) {
        for (DepartmentRow row : departmentRows) {
            put(departments, ambiguousDepartments, row.name(), row.id());
        }
        for (PositionRow row : positionRows) {
            put(positions, ambiguousPositions, row.name(), row.id());
        }
    }

    public Long department(String raw) {
        return resolve(departments, ambiguousDepartments, raw,
                PersonnelExcelTexts.MSG_DEPARTMENT_NOT_FOUND,
                PersonnelExcelTexts.MSG_DEPARTMENT_AMBIGUOUS);
    }

    public Long position(String raw) {
        return resolve(positions, ambiguousPositions, raw,
                PersonnelExcelTexts.MSG_POSITION_NOT_FOUND,
                PersonnelExcelTexts.MSG_POSITION_AMBIGUOUS);
    }

    private static void put(Map<String, Long> ids, Set<String> ambiguous, String name, Long id) {
        String key = OaTexts.trim(name);
        if (!OaTexts.hasText(key)) {
            return;
        }
        if (ids.putIfAbsent(key, id) != null) {
            ambiguous.add(key);
        }
    }

    private static Long resolve(Map<String, Long> ids, Set<String> ambiguous, String raw,
            String notFound, String ambiguousMessage) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        String key = OaTexts.trim(raw);
        if (ambiguous.contains(key)) {
            throw PersonnelExcelCellUtils.rowError(String.format(ambiguousMessage, key));
        }
        Long id = ids.get(key);
        if (id == null) {
            throw PersonnelExcelCellUtils.rowError(String.format(notFound, key));
        }
        return id;
    }
}
