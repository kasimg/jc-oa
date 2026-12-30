package com.jc.oa.hros.org.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.ClosedDepartmentView;
import com.jc.oa.hros.org.dto.DepartmentNodeView;
import com.jc.oa.hros.org.dto.DepartmentSelectRowView;
import com.jc.oa.hros.org.dto.DepartmentView;
import com.jc.oa.hros.org.dto.JobCategoryNodeView;
import com.jc.oa.hros.org.dto.OrgChangeHistoryView;
import com.jc.oa.hros.org.dto.OrgTypeView;
import com.jc.oa.hros.org.entity.OrgChangeHistoryEntity;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.entity.OrgJobCategoryEntity;
import com.jc.oa.hros.org.entity.OrgTypeEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 组织架构域读映射单源 (红线 E20: 纯函数单向 entity→view, 跨表反查参数化传入)。
 * 树组装带 visited 保护: 库里若已存在环数据 (脏写), 组装时跳过重复节点而不是无限递归。
 */
public final class OrgMapping {

    /** 根节点分组键 (parentId == null 折 0, Map 键不允许 null) */
    private static final long ROOT_KEY = 0L;

    private OrgMapping() {
    }

    /** 组织类型字典行视图 (只读字典, §7.2 翻案) */
    public static OrgTypeView orgTypeView(OrgTypeEntity t) {
        return new OrgTypeView(t.getId(), t.getTypeKey(), OaTexts.text(t.getName()),
                t.getSort(), t.getIsDefault(), t.getIsUsed());
    }

    /** 部门单行视图 (写端点回读; categoryName 由查询侧字典反查参数化传入; code = serialNo 迁移期镜像列) */
    public static DepartmentView departmentView(OrgDepartmentEntity d, String categoryName) {
        return new DepartmentView(d.getId(), d.getParentId(), OaTexts.text(d.getName()),
                OaTexts.text(d.getSerialNo()), OaTexts.text(d.getSerialNo()),
                d.getCategory(), OaTexts.text(categoryName),
                d.getStatus(), OrgDepartmentStatusEnum.textOf(d.getStatus()),
                OaTexts.text(d.getShortName()), OaTexts.text(d.getAbility()),
                OaTexts.text(d.getDescription()), OaTexts.text(d.getRemark()),
                d.getIsVirtual() != null && d.getIsVirtual(),
                d.getOpenDate(), d.getCloseDate(), OaTexts.text(d.getCloseReason()),
                OaTexts.text(d.getLeaderName()), OaTexts.text(d.getBranchLeaderName()),
                d.getLeaderEmpId(), d.getBranchLeaderEmpId(), d.getSort());
    }

    /** 部门树: rows 须已按 sort 升序 + id 升序取出 (查询侧负责排序, 分组保持组内出现序) */
    public static List<DepartmentNodeView> departmentTree(List<OrgDepartmentEntity> rows,
            Map<Integer, String> categoryNames) {
        Map<Long, List<OrgDepartmentEntity>> byParent = groupByParent(
                rows, d -> keyOf(d.getParentId()));
        return buildDepartments(byParent, ROOT_KEY, categoryNames, new HashSet<>());
    }

    /** 变更留痕行视图 (created_at → 毫秒时间戳, 原站 add_dt 形态; Jackson 字段级数字出口) */
    public static OrgChangeHistoryView changeHistoryView(OrgChangeHistoryEntity h) {
        Long millis = h.getCreatedAt() == null ? null
                : h.getCreatedAt().atZone(OaTime.ZONE).toInstant().toEpochMilli();
        return new OrgChangeHistoryView(OaTexts.text(h.getContent()), OaTexts.text(h.getLink()),
                OaTexts.text(h.getLinkText()), OaTexts.text(h.getRemark()), millis);
    }

    /** 回收站行视图 (父链文本 + 操作人显示名由查询侧参数化传入; 原站 sup_department_id 置 null) */
    public static ClosedDepartmentView closedDepartmentView(OrgDepartmentEntity d, String categoryName,
            String fullSupDepartmentName, String hrName) {
        return new ClosedDepartmentView(d.getId(), OaTexts.text(d.getName()),
                OaTexts.text(d.getSerialNo()), d.getCategory(), OaTexts.text(categoryName),
                d.getStatus(), OrgDepartmentStatusEnum.textOf(d.getStatus()),
                OaTexts.text(d.getShortName()), d.getOpenDate(), d.getCloseDate(),
                OaTexts.text(d.getCloseReason()), OaTexts.text(d.getLeaderName()),
                OaTexts.text(d.getBranchLeaderName()), OaTexts.text(fullSupDepartmentName),
                d.getUpdatedBy(), OaTexts.text(hrName), d.getSort());
    }

    /** 平铺搜索行视图 (fullName 全路径 + 根起算层级由查询侧算好传入) */
    public static DepartmentSelectRowView departmentSelectRow(OrgDepartmentEntity d, String fullName,
            int level, String categoryName) {
        return new DepartmentSelectRowView(d.getId(), d.getParentId(), OaTexts.text(d.getName()),
                fullName, level, d.getStatus(), OrgDepartmentStatusEnum.textOf(d.getStatus()),
                d.getCategory(), OaTexts.text(categoryName), OaTexts.text(d.getSerialNo()));
    }

    /** 斜杠全路径 (含自身; 父链查无/成环时收敛为已走到的前缀, 不死循环) */
    public static String departmentFullName(Map<Long, OrgDepartmentEntity> rowsById,
            OrgDepartmentEntity department) {
        List<OrgDepartmentEntity> chain = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        OrgDepartmentEntity cursor = department;
        while (cursor != null && visited.add(cursor.getId())) {
            chain.add(cursor);
            cursor = cursor.getParentId() == null ? null : rowsById.get(cursor.getParentId());
        }
        List<String> names = new ArrayList<>(chain.size());
        for (int i = chain.size() - 1; i >= 0; i--) {
            names.add(OaTexts.text(chain.get(i).getName()));
        }
        return String.join(OrgConstants.FULL_NAME_SEPARATOR, names);
    }

    /** 根起算层级 (自身单节点 = 1; 父链查无即断) */
    public static int departmentLevel(Map<Long, OrgDepartmentEntity> rowsById,
            OrgDepartmentEntity department) {
        Set<Long> visited = new HashSet<>();
        int level = 0;
        OrgDepartmentEntity cursor = department;
        while (cursor != null && visited.add(cursor.getId())) {
            level++;
            cursor = cursor.getParentId() == null ? null : rowsById.get(cursor.getParentId());
        }
        return level;
    }

    /** 岗位类别树: positionCountByCategory = 类别直属岗位数 (查询侧一次分组反查传入); 根层级 = 1 */
    public static List<JobCategoryNodeView> categoryTree(List<OrgJobCategoryEntity> rows,
            Map<Long, Integer> positionCountByCategory) {
        Map<Long, List<OrgJobCategoryEntity>> byParent = groupByParent(
                rows, c -> keyOf(c.getParentId()));
        return buildCategories(byParent, ROOT_KEY, 1, positionCountByCategory, new HashSet<>());
    }

    private static <T> Map<Long, List<T>> groupByParent(List<T> rows, Function<T, Long> parentKey) {
        Map<Long, List<T>> byParent = new LinkedHashMap<>();
        for (T row : rows) {
            byParent.computeIfAbsent(parentKey.apply(row), k -> new ArrayList<>()).add(row);
        }
        return byParent;
    }

    private static List<DepartmentNodeView> buildDepartments(Map<Long, List<OrgDepartmentEntity>> byParent,
            long parentKey, Map<Integer, String> categoryNames, Set<Long> visited) {
        List<OrgDepartmentEntity> children = byParent.get(parentKey);
        if (children == null) {
            return List.of();
        }
        List<DepartmentNodeView> nodes = new ArrayList<>(children.size());
        for (OrgDepartmentEntity d : children) {
            if (!visited.add(d.getId())) {
                continue; // 环数据保护: 已进树的节点不再展开
            }
            List<DepartmentNodeView> sub = buildDepartments(byParent, d.getId(), categoryNames, visited);
            nodes.add(new DepartmentNodeView(d.getId(), d.getParentId(), OaTexts.text(d.getName()),
                    OaTexts.text(d.getSerialNo()), OaTexts.text(d.getSerialNo()),
                    d.getCategory(), OaTexts.text(categoryNames.get(d.getCategory())),
                    d.getStatus(), OrgDepartmentStatusEnum.textOf(d.getStatus()),
                    d.getSort(), sub.size(), sub));
        }
        return nodes;
    }

    private static List<JobCategoryNodeView> buildCategories(Map<Long, List<OrgJobCategoryEntity>> byParent,
            long parentKey, int level, Map<Long, Integer> positionCount, Set<Long> visited) {
        List<OrgJobCategoryEntity> children = byParent.get(parentKey);
        if (children == null) {
            return List.of();
        }
        List<JobCategoryNodeView> nodes = new ArrayList<>(children.size());
        for (OrgJobCategoryEntity c : children) {
            if (!visited.add(c.getId())) {
                continue;
            }
            List<JobCategoryNodeView> sub = buildCategories(byParent, c.getId(), level + 1,
                    positionCount, visited);
            String description = OaTexts.text(c.getDescription());
            nodes.add(new JobCategoryNodeView(c.getId(), c.getParentId(),
                    OaTexts.text(c.getName()), OaTexts.text(c.getCode()), description,
                    description, c.getSort(), categorySortText(c.getId()), level,
                    positionCount.getOrDefault(c.getId(), 0), sub));
        }
        return nodes;
    }

    /** 类别 sort_text 原站 "9999"+8 位数字 (建档自增形态); id 缺失回 12 个 0 的兜底 */
    private static String categorySortText(Long id) {
        return id == null ? OrgConstants.JOB_CATEGORY_SORT_TEXT_DEFAULT
                : String.format(OrgConstants.JOB_CATEGORY_SORT_TEXT, id);
    }

    private static long keyOf(Long parentId) {
        return parentId == null ? ROOT_KEY : parentId;
    }
}
