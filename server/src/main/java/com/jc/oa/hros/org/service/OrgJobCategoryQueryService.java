package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.JobCategoryNodeView;
import com.jc.oa.hros.org.entity.OrgJobCategoryEntity;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.mapper.OrgJobCategoryMapper;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.mapping.OrgMapping;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位类别读服务: 树组装 + 名称反查; 节点带直属岗位数 (一次分组统计, 不逐行发 SQL)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgJobCategoryQueryService {

    private final OrgJobCategoryMapper categoryMapper;
    private final OrgPositionMapper positionMapper;

    /** GET /api/org/job-categories 行集 */
    public List<JobCategoryNodeView> tree() {
        return OrgMapping.categoryTree(allSorted(), positionCountByCategory());
    }

    /** id → 类别名 映射 (岗位行旧 web 别名拼名用) */
    public Map<Long, String> nameById() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgJobCategoryEntity c : allSorted()) {
            out.put(c.getId(), OaTexts.text(c.getName()));
        }
        return out;
    }

    /** id → 斜杠全路径 (岗位行 jobTitleGroupFullname; 包内读服务消费, Map 不出 service 边界) */
    Map<Long, String> fullNameById() {
        List<OrgJobCategoryEntity> all = allSorted();
        Map<Long, OrgJobCategoryEntity> byId = new LinkedHashMap<>();
        for (OrgJobCategoryEntity c : all) {
            byId.put(c.getId(), c);
        }
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgJobCategoryEntity c : all) {
            out.put(c.getId(), fullName(byId, c));
        }
        return out;
    }

    /** 类别自身起的斜杠全路径 (根在前; 环数据不死循环) */
    private static String fullName(Map<Long, OrgJobCategoryEntity> byId,
            OrgJobCategoryEntity category) {
        List<String> names = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        OrgJobCategoryEntity cursor = category;
        while (cursor != null && visited.add(cursor.getId())) {
            names.add(OaTexts.text(cursor.getName()));
            cursor = cursor.getParentId() == null ? null : byId.get(cursor.getParentId());
        }
        Collections.reverse(names);
        return String.join(OrgConstants.FULL_NAME_SEPARATOR, names);
    }

    /** 单行 (可空语义方法: null = 不存在/已删) */
    public OrgJobCategoryEntity findOrNull(Long id) {
        return id == null ? null : categoryMapper.selectById(id);
    }

    public List<OrgJobCategoryEntity> allSorted() {
        return categoryMapper.selectList(Wrappers.<OrgJobCategoryEntity>lambdaQuery()
                .orderByAsc(OrgJobCategoryEntity::getSort)
                .orderByAsc(OrgJobCategoryEntity::getId));
    }

    /** 类别直属岗位数 (全站一次分组, 避免逐类 N+1) */
    private Map<Long, Integer> positionCountByCategory() {
        Map<Long, Integer> counts = new LinkedHashMap<>();
        for (OrgPositionEntity p : positionMapper.selectList(
                Wrappers.<OrgPositionEntity>lambdaQuery())) {
            if (p.getJobTitleGroupId() != null) {
                counts.merge(p.getJobTitleGroupId(), 1, Integer::sum);
            }
        }
        return counts;
    }
}
