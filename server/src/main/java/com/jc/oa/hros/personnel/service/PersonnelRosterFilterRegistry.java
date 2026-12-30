package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.personnel.enums.CredentialsTypeEnum;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.DepartmentRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.PositionRow;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 员工花名册表头列白名单注册表 (列键与 web/src/views/personnel/index.vue 1:1 对齐)。
 */
@Component
@RequiredArgsConstructor
public class PersonnelRosterFilterRegistry {

    private static final int DEPT_PATH_DEPTH = 3;
    private static final String CREDENTIALS_EXPR = buildCredentialsExpr();

    private final PersonnelRefMapper refMapper;

    /** 构建当前维表快照对应的列白名单。 */
    public TableFilterRegistry registry() {
        Map<String, String> deptLabels = buildDeptLabels();
        Map<String, String> posLabels = buildPositionLabels();
        return TableFilterRegistry.builder()
                .textCol("empNo", "e.emp_no", Set.of("empNo"))
                .textCol("empName", "e.emp_name", Set.of("empName"))
                .textCol("mobile", "e.mobile", Set.of("mobile"))
                .longDictCol("department", "e.department_id", "NULLIF(BTRIM(d.name), '')",
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of("department", "depId", "depName", "depName1", "depName2", "depName3"))
                .longDictCol("positionName", "e.position_id", "NULLIF(BTRIM(p.name), '')",
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of("positionName", "jobTitleName"))
                .intDictCol("workTypeText", "e.work_type",
                        raw -> TableFilterLabelSupport.intLabel(raw, WorkTypeEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(
                                WorkTypeEnum.values(), WorkTypeEnum::code, WorkTypeEnum::text, kw),
                        Set.of("workTypeText", "workType"))
                .intDictCol("status", "e.work_status",
                        raw -> TableFilterLabelSupport.intLabel(raw, WorkStatusEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(
                                WorkStatusEnum.values(), WorkStatusEnum::code, WorkStatusEnum::text, kw),
                        Set.of("status", "workStatus"))
                .dateCol("hireDate", "e.hire_date", Set.of("hireDate"))
                .textCol("credentials", CREDENTIALS_EXPR,
                        Set.of("credentials", "credentialsType", "credentialsNo"))
                .build();
    }

    private Map<String, String> buildDeptLabels() {
        Map<Long, DepartmentRow> byId = new LinkedHashMap<>();
        for (DepartmentRow row : refMapper.departments()) {
            byId.put(row.id(), row);
        }
        Map<String, String> labels = new LinkedHashMap<>();
        for (DepartmentRow row : byId.values()) {
            labels.put(String.valueOf(row.id()), deptPath(row, byId));
        }
        return labels;
    }

    private Map<String, String> buildPositionLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (PositionRow row : refMapper.positions()) {
            labels.put(String.valueOf(row.id()), OaTexts.text(row.name()));
        }
        return labels;
    }

    private static String deptPath(DepartmentRow dept, Map<Long, DepartmentRow> all) {
        List<String> parts = new ArrayList<>();
        DepartmentRow cursor = dept;
        int depth = 0;
        while (cursor != null && depth < DEPT_PATH_DEPTH) {
            if (OaTexts.hasText(cursor.name())) {
                parts.add(0, OaTexts.trim(cursor.name()));
            }
            cursor = cursor.parentId() == null ? null : all.get(cursor.parentId());
            depth++;
        }
        return String.join(" / ", parts);
    }

    private static String buildCredentialsExpr() {
        StringBuilder sb = new StringBuilder("NULLIF(BTRIM(CONCAT_WS(' ', CASE e.credentials_type");
        for (CredentialsTypeEnum item : CredentialsTypeEnum.values()) {
            sb.append(" WHEN ").append(item.code())
                    .append(" THEN '").append(item.text().replace("'", "''")).append("'");
        }
        sb.append(" ELSE NULL END, NULLIF(BTRIM(e.credentials_no), ''))), '')");
        return sb.toString();
    }
}
