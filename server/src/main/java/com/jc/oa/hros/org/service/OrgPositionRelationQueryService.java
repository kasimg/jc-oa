package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.PositionRefView;
import com.jc.oa.hros.org.dto.PositionRelationView;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.entity.OrgPositionRelationEntity;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.mapper.OrgPositionRelationMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位汇报关系读服务 (原站 job_title/relation/info, §7.3 seq=141/155)。
 * 父岗/子岗都从同一条边表读, 所以「从子岗设父」与「从父岗设子」看到的是同一份关系;
 * 文本快照列随写口同步, 这里照实回显。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgPositionRelationQueryService {

    private final OrgPositionRelationMapper relationMapper;
    private final OrgPositionMapper positionMapper;
    private final OrgPositionQueryService positionQueryService;

    /** 单岗汇报关系 (id 非法/查无 → ORG-1021) */
    public PositionRelationView info(String rawId) {
        Long id = OrgIdUtils.parseOrNull(rawId);
        return infoById(OrgErrorCode.POSITION_NOT_FOUND
                .require(positionQueryService.findOrNull(id)).getId());
    }

    /** 单岗汇报关系 (id 已解析, 供写口回读) */
    public PositionRelationView infoById(Long id) {
        OrgPositionEntity self = OrgErrorCode.POSITION_NOT_FOUND.require(
                positionQueryService.findOrNull(id));
        List<OrgPositionRelationEntity> parentEdges = relationMapper.selectList(
                Wrappers.<OrgPositionRelationEntity>lambdaQuery()
                        .eq(OrgPositionRelationEntity::getJobTitleId, id)
                        .orderByAsc(OrgPositionRelationEntity::getParentJobTitleId));
        List<OrgPositionRelationEntity> childEdges = relationMapper.selectList(
                Wrappers.<OrgPositionRelationEntity>lambdaQuery()
                        .eq(OrgPositionRelationEntity::getParentJobTitleId, id)
                        .orderByAsc(OrgPositionRelationEntity::getJobTitleId));
        Set<Long> ids = new LinkedHashSet<>();
        parentEdges.forEach(e -> ids.add(e.getParentJobTitleId()));
        childEdges.forEach(e -> ids.add(e.getJobTitleId()));
        Map<Long, String> names = nameByIds(ids);
        List<PositionRefView> parents = parentEdges.stream()
                .map(e -> new PositionRefView(e.getParentJobTitleId(),
                        OaTexts.text(names.get(e.getParentJobTitleId()))))
                .toList();
        List<PositionRefView> children = childEdges.stream()
                .map(e -> new PositionRefView(e.getJobTitleId(),
                        OaTexts.text(names.get(e.getJobTitleId()))))
                .toList();
        return new PositionRelationView(OaTexts.text(self.getParentJobTitleText()),
                OaTexts.text(self.getChildrenJobTitleText()), parents, children);
    }

    /** 岗位 id → 名称 (一次批量反查, 未删行; 缺行不回) */
    private Map<Long, String> nameByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgPositionEntity row : positionMapper.selectBatchIds(ids)) {
            out.put(row.getId(), OaTexts.text(row.getName()));
        }
        return out;
    }
}
