package com.jc.oa.hros.org.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.OrgScopeCategoryView;
import com.jc.oa.hros.org.dto.OrgScopeInfoReadResult;
import com.jc.oa.hros.org.dto.OrgScopeNodeView;
import com.jc.oa.hros.org.dto.OrgSwitchReadResult;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.entity.OrgWorkAreaEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 租户开关 / 数据范围读映射单源 (红线 E20: 纯函数 entity → view)。
 *
 * <p>is_select 逐节点布尔 (祖先勾选不自动下钻): select_all=true 时全 true, 否则看明细集合
 * 是否含该 id。树只含未删且启用的行 (由查询服务过滤后传入); 根 level=1。</p>
 */
public final class OrgScopeMapping {

    private OrgScopeMapping() {
    }

    /** 开关视图: 缺行 (Map 无键) 按 false 兜底, 键形与样本 7 键一致 */
    public static OrgSwitchReadResult switchView(Map<String, Boolean> values) {
        return new OrgSwitchReadResult(
                value(values, OrgConstants.SWITCH_USED_CONTRACT_COMPANY),
                value(values, OrgConstants.SWITCH_USED_EMP_NO),
                value(values, OrgConstants.SWITCH_USED_JOB_GROUP),
                value(values, OrgConstants.SWITCH_USED_JOB_LEVEL),
                value(values, OrgConstants.SWITCH_USED_WORK_CITY),
                value(values, OrgConstants.SWITCH_USED_WORK_PLACE),
                value(values, OrgConstants.SWITCH_USED_WORK_TYPE));
    }

    /** 四类对象视图 (顺序照原站样本: work_area / dept / contract_company / business_line) */
    public static OrgScopeInfoReadResult scopeInfo(OrgScopeCategoryView workArea,
            OrgScopeCategoryView dept, OrgScopeCategoryView contractCompany,
            OrgScopeCategoryView businessLine) {
        return new OrgScopeInfoReadResult(workArea, dept, contractCompany, businessLine);
    }

    /** 空类视图: objs 空 + select_all null → NON_EMPTY 序列化成 {} (照样本) */
    public static OrgScopeCategoryView emptyCategory() {
        return new OrgScopeCategoryView(List.of(), null);
    }

    /** 部门勾选树: rows 须已滤停用/逻辑删; 空集合同样回空对象 {} */
    public static OrgScopeCategoryView deptCategory(List<OrgDepartmentEntity> rows,
            boolean selectAll, Set<Long> selectedIds) {
        if (rows.isEmpty()) {
            return emptyCategory();
        }
        Map<Long, List<OrgDepartmentEntity>> byParent = new LinkedHashMap<>();
        for (OrgDepartmentEntity row : rows) {
            byParent.computeIfAbsent(row.getParentId(), key -> new ArrayList<>()).add(row);
        }
        return new OrgScopeCategoryView(deptNodes(byParent, null, 1, selectAll, selectedIds,
                new HashSet<>()), selectAll);
    }

    /** 工作区域勾选树 (层级由树递归现算, 根=1; 虚拟根 unknown_group 不入表也不出 objs) */
    public static OrgScopeCategoryView workAreaCategory(List<OrgWorkAreaEntity> rows,
            boolean selectAll, Set<Long> selectedIds) {
        if (rows.isEmpty()) {
            return emptyCategory();
        }
        Map<Long, List<OrgWorkAreaEntity>> byParent = new LinkedHashMap<>();
        for (OrgWorkAreaEntity row : rows) {
            byParent.computeIfAbsent(row.getParentId(), key -> new ArrayList<>()).add(row);
        }
        return new OrgScopeCategoryView(areaNodes(byParent, null, 1, selectAll, selectedIds,
                new HashSet<>()), selectAll);
    }

    /** 部门递归 (visited 防脏环: 已进树节点不再展开) */
    private static List<OrgScopeNodeView> deptNodes(
            Map<Long, List<OrgDepartmentEntity>> byParent, Long parentId, int level,
            boolean selectAll, Set<Long> selectedIds, Set<Long> visited) {
        List<OrgScopeNodeView> out = new ArrayList<>();
        for (OrgDepartmentEntity row : byParent.getOrDefault(parentId, List.of())) {
            if (!visited.add(row.getId())) {
                continue;
            }
            out.add(new OrgScopeNodeView(String.valueOf(row.getId()),
                    row.getParentId() == null ? null : String.valueOf(row.getParentId()),
                    OaTexts.text(row.getName()), level, row.getSort(),
                    selectAll || selectedIds.contains(row.getId()),
                    deptNodes(byParent, row.getId(), level + 1, selectAll, selectedIds, visited)));
        }
        return List.copyOf(out);
    }

    /** 工作区域递归 (visited 防脏环) */
    private static List<OrgScopeNodeView> areaNodes(
            Map<Long, List<OrgWorkAreaEntity>> byParent, Long parentId, int level,
            boolean selectAll, Set<Long> selectedIds, Set<Long> visited) {
        List<OrgScopeNodeView> out = new ArrayList<>();
        for (OrgWorkAreaEntity row : byParent.getOrDefault(parentId, List.of())) {
            if (!visited.add(row.getId())) {
                continue;
            }
            out.add(new OrgScopeNodeView(String.valueOf(row.getId()),
                    row.getParentId() == null ? null : String.valueOf(row.getParentId()),
                    OaTexts.text(row.getName()), level, row.getSort(),
                    selectAll || selectedIds.contains(row.getId()),
                    areaNodes(byParent, row.getId(), level + 1, selectAll, selectedIds, visited)));
        }
        return List.copyOf(out);
    }

    private static boolean value(Map<String, Boolean> values, String key) {
        return Boolean.TRUE.equals(values.get(key));
    }
}
