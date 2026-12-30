package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.org.dto.JobPositionView;
import com.jc.oa.hros.org.entity.OrgJobPositionEntity;
import com.jc.oa.hros.org.mapper.OrgJobPositionMapper;
import com.jc.oa.hros.org.mapping.OrgJobPositionMapping;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 职务字典读服务: 扁平列表按 sort/id 升序 (原站 simple_list 口径)。
 * 与岗位/职级无联表, 无跨表反查。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgJobPositionQueryService {

    private final OrgJobPositionMapper jobPositionMapper;

    /** GET /api/org/job-positions 行集 */
    public List<JobPositionView> list() {
        return allSorted().stream().map(OrgJobPositionMapping::jobPositionView).toList();
    }

    /** 全量未删行 (sort + id 升序, 同 sort 稳定) */
    public List<OrgJobPositionEntity> allSorted() {
        return jobPositionMapper.selectList(Wrappers.<OrgJobPositionEntity>lambdaQuery()
                .orderByAsc(OrgJobPositionEntity::getSort)
                .orderByAsc(OrgJobPositionEntity::getId));
    }

    /** 单行 (可空语义方法: null = 不存在/已删) */
    public OrgJobPositionEntity findOrNull(Long id) {
        return id == null ? null : jobPositionMapper.selectById(id);
    }
}
