package com.jc.oa.hros.personnel.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 花名册筛选条件 (企微人事口径): tab 码 + 关键词 + 组织/用工性质/在职状态/性别/学历/职级 +
 * 入职日与合同到期日区间 + 统一表头筛选与单列三态排序。所有条件 AND 组合; null = 不筛选。
 */
public record PersonnelRosterFilterRequest(
        Integer type,
        String keyword,
        Long departmentId,
        Long positionId,
        List<Integer> workTypes,
        List<Integer> workStatuses,
        Integer sex,
        Integer education,
        Long jobLevelId,
        LocalDate hireFrom,
        LocalDate hireTo,
        LocalDate contractFrom,
        LocalDate contractTo,
        String colFilters,
        String sortKey,
        String sortDir) {

    public PersonnelRosterFilterRequest(
            Integer type,
            String keyword,
            Long departmentId,
            Long positionId,
            List<Integer> workTypes,
            List<Integer> workStatuses,
            Integer sex,
            Integer education,
            Long jobLevelId,
            LocalDate hireFrom,
            LocalDate hireTo,
            LocalDate contractFrom,
            LocalDate contractTo) {
        this(type, keyword, departmentId, positionId, workTypes, workStatuses, sex, education,
                jobLevelId, hireFrom, hireTo, contractFrom, contractTo, null, null, null);
    }
}
