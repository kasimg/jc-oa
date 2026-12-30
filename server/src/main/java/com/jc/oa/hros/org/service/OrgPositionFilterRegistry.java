package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.org.enums.OrgPositionStatusEnum;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 岗位分页列表表头列白名单注册表
 * (列键与 OrgPositionPanel.vue / OrgDeptPositionPanel.vue 1:1 对齐)。
 */
@Component
@RequiredArgsConstructor
public class OrgPositionFilterRegistry {

    private static final String MARKS_EXPR = "NULLIF(CONCAT_WS(',',"
            + " CASE WHEN p.is_management THEN '管理岗' END,"
            + " CASE WHEN p.is_key_role THEN '关键岗' END,"
            + " CASE WHEN p.is_developer THEN '研发岗' END), '')";

    private static final String LEVEL_RANGE_EXPR = "NULLIF(CONCAT_WS(' · ',"
            + " CASE WHEN ld.name IS NOT NULL THEN '默认 ' || ld.name END,"
            + " CASE WHEN lt.name IS NOT NULL THEN '最高 ' || lt.name END,"
            + " CASE WHEN lf.name IS NOT NULL THEN '最低 ' || lf.name END), '')";

    private final OrgJobCategoryQueryService categoryQueryService;
    private final OrgDepartmentQueryService departmentQueryService;

    /** 构建岗位列表列白名单。 */
    public TableFilterRegistry registry() {
        Map<String, String> categoryLabels = toStringKeyMap(categoryQueryService.fullNameById());
        Map<String, String> deptLabels = toStringKeyMap(departmentQueryService.nameById());
        return TableFilterRegistry.builder()
                .textCol("posName", "p.name", Set.of("posName", "name"))
                .textCol("jobTitleNumber", "p.job_title_number", Set.of("jobTitleNumber"))
                .textCol("alias", "p.alias", Set.of("alias"))
                .longDictCol("jobTitleGroupFullname", "p.job_title_group_id",
                        "NULLIF(BTRIM(jc.name), '')",
                        categoryLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(categoryLabels, kw),
                        Set.of("jobTitleGroupFullname", "jobTitleGroupId", "categoryName"))
                .longDictCol("departmentName", "p.department_id",
                        "NULLIF(BTRIM(d.name), '')",
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of("departmentName", "departmentId"))
                .multiCol("marks", MARKS_EXPR,
                        Set.of("marks", "isManagement", "isKeyRole", "isDeveloper"))
                .textCol("levelRange", LEVEL_RANGE_EXPR,
                        Set.of("levelRange", "defaultJobLevelId", "jobLevelTopId", "jobLevelFloorId"))
                .intDictCol("status", "p.status",
                        raw -> TableFilterLabelSupport.intLabel(raw, OrgPositionStatusEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(
                                OrgPositionStatusEnum.values(), OrgPositionStatusEnum::code, OrgPositionStatusEnum::text, kw),
                        Set.of("status"))
                .textCol("postRoleName", "pr.role_name", Set.of("postRoleName"))
                .numberCol("currentEmpCount", "COALESCE(hc.current_cnt, 0)",
                        Set.of("currentEmpCount"))
                .build();
    }

    private static Map<String, String> toStringKeyMap(Map<Long, String> src) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<Long, String> entry : src.entrySet()) {
            out.put(String.valueOf(entry.getKey()), OaTexts.text(entry.getValue()));
        }
        return out;
    }
}
