package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgExcelConstants;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.entity.OrgJobCategoryEntity;
import com.jc.oa.hros.org.entity.OrgTypeEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.util.OrgExcelCellUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 导入用的字典/树快照 (每批读一次, 导入新增后重建):
 * 部门只把「启用」行当父级/所属部门候选 (停用整树不可再挂新节点),
 * 名称重名时要求填斜杠全路径 (与错误文案「请填写完整路径」同口径)。
 * 快照内部用包内可见方法取 Map (红线: 公开 service 方法禁 Map 出参)。
 */
@Component
@RequiredArgsConstructor
public class OrgExcelImportCatalog {

    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgJobCategoryQueryService categoryQueryService;
    private final OrgTypeQueryService typeQueryService;

    /** 部门快照: 启用行名称 / 全量全路径 */
    static final class DepartmentSnapshot {

        private final Map<Long, String> openNames;
        private final Map<Long, String> fullPaths;

        DepartmentSnapshot(Map<Long, String> openNames, Map<Long, String> fullPaths) {
            this.openNames = openNames;
            this.fullPaths = fullPaths;
        }

        Map<Long, String> openNames() {
            return openNames;
        }

        Map<Long, String> fullPaths() {
            return fullPaths;
        }
    }

    /** 岗位类别快照: 全量类别 (类别无停用态) 名称与全路径 */
    static final class CategorySnapshot {

        private final Map<Long, String> names;
        private final Map<Long, String> fullPaths;

        CategorySnapshot(Map<Long, String> names, Map<Long, String> fullPaths) {
            this.names = names;
            this.fullPaths = fullPaths;
        }

        Map<Long, String> names() {
            return names;
        }

        Map<Long, String> fullPaths() {
            return fullPaths;
        }
    }

    DepartmentSnapshot departments() {
        Map<Long, String> openNames = new LinkedHashMap<>();
        for (OrgDepartmentEntity row : departmentQueryService.allSorted()) {
            if (OrgDepartmentStatusEnum.ofCode(row.getStatus()) != OrgDepartmentStatusEnum.CLOSED) {
                openNames.put(row.getId(), OaTexts.text(row.getName()));
            }
        }
        return new DepartmentSnapshot(openNames, departmentQueryService.fullNameById());
    }

    CategorySnapshot categories() {
        Map<Long, String> names = new LinkedHashMap<>();
        for (OrgJobCategoryEntity row : categoryQueryService.allSorted()) {
            names.put(row.getId(), OaTexts.text(row.getName()));
        }
        return new CategorySnapshot(names, categoryQueryService.fullNameById());
    }

    /** 组织类型名称 → type_key (13 预置字典, 按名称匹配) */
    Map<String, Integer> typeKeys() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (OrgTypeEntity row : typeQueryService.allSorted()) {
            out.putIfAbsent(OaTexts.text(row.getName()), row.getTypeKey());
        }
        return out;
    }

    /** 上级部门 (启用行内按名称/全路径定位; 空入参不调用) */
    Long resolveParentId(String raw, DepartmentSnapshot snapshot) {
        return matchReference(raw, snapshot.openNames(), snapshot.fullPaths(),
                OrgExcelConstants.MSG_PARENT_NOT_FOUND, OrgExcelConstants.MSG_PARENT_AMBIGUOUS);
    }

    /** 岗位所属部门 (启用行内按名称/全路径定位) */
    Long resolveDepartmentId(String raw, DepartmentSnapshot snapshot) {
        return matchReference(raw, snapshot.openNames(), snapshot.fullPaths(),
                OrgExcelConstants.MSG_DEPARTMENT_NAME_NOT_FOUND,
                OrgExcelConstants.MSG_DEPARTMENT_NAME_AMBIGUOUS);
    }

    /** 岗位类别 (按名称/全路径定位) */
    Long resolveCategoryId(String raw, CategorySnapshot snapshot) {
        return matchReference(raw, snapshot.names(), snapshot.fullPaths(),
                OrgExcelConstants.MSG_CATEGORY_NOT_FOUND,
                OrgExcelConstants.MSG_CATEGORY_AMBIGUOUS);
    }

    /** 组织类型 (字典名精确匹配; 查无折行错误) */
    Integer resolveTypeKey(String raw, Map<String, Integer> typeKeys) {
        String value = OaTexts.trim(raw);
        Integer key = typeKeys.get(value);
        if (key == null) {
            throw OrgExcelCellUtils.rowError(
                    String.format(OrgExcelConstants.MSG_TYPE_NOT_FOUND, value));
        }
        return key;
    }

    /**
     * 名称引用归一: 带斜杠 = 全路径精确匹配, 否则名称精确匹配;
     * 重名报「请填写完整路径」, 查无报不存在。候选范围由调用方给的 names 决定 (启用/全量)。
     */
    private static Long matchReference(String raw, Map<Long, String> names,
            Map<Long, String> fullPaths, String notFoundMessage, String ambiguousMessage) {
        String value = OaTexts.trim(raw);
        boolean pathForm = value.contains(OrgConstants.FULL_NAME_SEPARATOR);
        List<Long> hits = new ArrayList<>();
        for (Map.Entry<Long, String> entry : names.entrySet()) {
            String candidate = pathForm ? fullPaths.get(entry.getKey()) : entry.getValue();
            if (value.equals(candidate)) {
                hits.add(entry.getKey());
            }
        }
        if (hits.size() == 1) {
            return hits.get(0);
        }
        if (hits.size() > 1) {
            throw OrgExcelCellUtils.rowError(String.format(ambiguousMessage, value));
        }
        throw OrgExcelCellUtils.rowError(String.format(notFoundMessage, value));
    }
}
