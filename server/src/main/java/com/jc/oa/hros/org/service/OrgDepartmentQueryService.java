package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.dto.DepartmentNodeView;
import com.jc.oa.hros.org.dto.DepartmentSelectRowView;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.mapper.OrgDepartmentMapper;
import com.jc.oa.hros.org.mapping.OrgMapping;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门读服务: 树组装 + 名称反查 (同域内岗位视图拼名共用)。
 * 排序口径 = sort 升序 + id 升序稳定 (组内出现序即渲染序, 见 OrgMapping 分组注释);
 * tree 只回启用节点 —— 停用整棵子树进回收站 (list/closed), 照实测 §7.1「停用后 tree 消失」。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgDepartmentQueryService {

    private final OrgDepartmentMapper departmentMapper;
    private final OrgTypeQueryService typeQueryService;

    /** GET /api/org/departments 行集: 启用态全树 (逻辑删天然被 @TableLogic 滤除, 停用行在此滤) */
    public List<DepartmentNodeView> tree() {
        List<OrgDepartmentEntity> enabled = allSorted().stream()
                .filter(d -> !Integer.valueOf(OrgDepartmentStatusEnum.CLOSED.code()).equals(d.getStatus()))
                .toList();
        return OrgMapping.departmentTree(enabled, typeQueryService.nameByKey());
    }

    /** 全量未删行 (写侧环校验与查询侧树组装共用; 含停用行, 停用过滤在 tree 组装处) */
    public List<OrgDepartmentEntity> allSorted() {
        return departmentMapper.selectList(Wrappers.<OrgDepartmentEntity>lambdaQuery()
                .orderByAsc(OrgDepartmentEntity::getSort)
                .orderByAsc(OrgDepartmentEntity::getId));
    }

    /** id → 部门名 映射 (岗位行拼名用; 查无 = 消费侧折空串) */
    public Map<Long, String> nameById() {
        return allSorted().stream().collect(Collectors.toMap(OrgDepartmentEntity::getId,
                d -> OaTexts.text(d.getName()), (a, b) -> a));
    }

    /** id → 整行 映射 (写侧父链校验用) */
    public Map<Long, OrgDepartmentEntity> rowsById() {
        return allSorted().stream().collect(Collectors.toMap(
                OrgDepartmentEntity::getId, Function.identity(), (a, b) -> a));
    }

    /** 单行 (可空语义方法: null = 不存在/已删/id 非数字, 调用方按场景折业务码) */
    public OrgDepartmentEntity findOrNull(Long id) {
        return id == null ? null : departmentMapper.selectById(id);
    }

    /**
     * 平铺搜索 (GET /api/org/department/select-search): 只出启用节点, name 为空 = 全量;
     * 行带斜杠全路径与根起算层级, 照 §7.1 list/select_search 形态。
     */
    public List<DepartmentSelectRowView> selectSearch(String name) {
        List<OrgDepartmentEntity> rows = allSorted();
        Map<Long, OrgDepartmentEntity> byId = rowsById(rows);
        String keyword = OaTexts.trim(name);
        Map<Integer, String> categoryNames = typeQueryService.nameByKey();
        return rows.stream()
                .filter(d -> !Integer.valueOf(OrgDepartmentStatusEnum.CLOSED.code()).equals(d.getStatus()))
                .filter(d -> keyword.isEmpty() || OaTexts.text(d.getName()).contains(keyword))
                .map(d -> OrgMapping.departmentSelectRow(d, OrgMapping.departmentFullName(byId, d),
                        OrgMapping.departmentLevel(byId, d), categoryNames.get(d.getCategory())))
                .toList();
    }

    /** 以 id 为根的整棵子树 (含自身; 停用整树/父链校验共用; 已访问集防脏环) */
    public List<OrgDepartmentEntity> subtree(Long rootId) {
        List<OrgDepartmentEntity> all = allSorted();
        Map<Long, List<OrgDepartmentEntity>> byParent = all.stream()
                .collect(Collectors.groupingBy(d -> d.getParentId() == null ? 0L : d.getParentId(),
                        LinkedHashMap::new, Collectors.toList()));
        Map<Long, OrgDepartmentEntity> byId = rowsById(all);
        List<OrgDepartmentEntity> out = new ArrayList<>();
        Deque<Long> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        queue.add(rootId);
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            if (!visited.add(current)) {
                continue;
            }
            OrgDepartmentEntity row = byId.get(current);
            if (row == null) {
                continue;
            }
            out.add(row);
            byParent.getOrDefault(current, List.of()).forEach(child -> queue.add(child.getId()));
        }
        return out;
    }

    /** 全量部门 id → 斜杠全路径 (导出与导入父链解析共用; 含停用行, 路径按 id 链现拼) */
    Map<Long, String> fullNameById() {
        List<OrgDepartmentEntity> rows = allSorted();
        Map<Long, OrgDepartmentEntity> byId = rowsById(rows);
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgDepartmentEntity row : rows) {
            out.put(row.getId(), OrgMapping.departmentFullName(byId, row));
        }
        return out;
    }

    /** 按组织编码反查 (导入更新按编码定位用; 编码可空且未删行内唯一, 可空语义方法) */
    OrgDepartmentEntity findBySerialNo(String serialNo) {
        if (!OaTexts.hasText(serialNo)) {
            return null;
        }
        return departmentMapper.selectOne(Wrappers.<OrgDepartmentEntity>lambdaQuery()
                .eq(OrgDepartmentEntity::getSerialNo, OaTexts.trim(serialNo)));
    }

    private static Map<Long, OrgDepartmentEntity> rowsById(List<OrgDepartmentEntity> rows) {
        return rows.stream().collect(Collectors.toMap(OrgDepartmentEntity::getId,
                Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }
}
