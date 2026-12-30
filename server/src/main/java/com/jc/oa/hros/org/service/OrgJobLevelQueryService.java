package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.JobGradeStatusView;
import com.jc.oa.hros.org.dto.JobGradeUsedView;
import com.jc.oa.hros.org.dto.JobLevelChannelTreeView;
import com.jc.oa.hros.org.dto.JobLevelNodeView;
import com.jc.oa.hros.org.dto.JobLevelView;
import com.jc.oa.hros.org.entity.OrgJobChannelEntity;
import com.jc.oa.hros.org.entity.OrgJobLevelEntity;
import com.jc.oa.hros.org.mapper.OrgJobLevelMapper;
import com.jc.oa.hros.org.mapping.OrgJobLevelMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 职级读服务: 平铺列表 (旧口)、通道分组树、职等候选/占用分布/开关观测。
 * 通道与分组名称一次反查后 Java 拼列 (红线 D19b 维表反查口径)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgJobLevelQueryService {

    private final OrgJobLevelMapper jobLevelMapper;
    private final OrgJobChannelQueryService channelQueryService;

    /** GET /api/org/job-levels 旧平铺行集 (通道 + 职等升序, 同值 id 稳定) */
    public List<JobLevelView> list() {
        return toViews(allSorted());
    }

    /** GET /api/org/job-levels/tree 通道分组树 (channelId/groupId 可空 = 不过滤) */
    public List<JobLevelChannelTreeView> tree(String rawChannelId, String rawGroupId) {
        Long channelId = OrgIdUtils.parseOrNull(rawChannelId);
        Long groupId = OrgIdUtils.parseOrNull(rawGroupId);
        List<OrgJobLevelEntity> rows = allSorted().stream()
                .filter(l -> channelId == null || channelId.equals(l.getChannelId()))
                .filter(l -> groupId == null || groupId.equals(l.getGroupId()))
                .toList();
        Map<Long, String> channelNames = channelQueryService.channelNameById();
        Map<Long, String> groupNames = channelQueryService.groupNameById();
        Map<Long, List<JobLevelNodeView>> byChannel = new LinkedHashMap<>();
        for (OrgJobLevelEntity l : rows) {
            if (l.getChannelId() == null) {
                continue;
            }
            byChannel.computeIfAbsent(l.getChannelId(), k -> new ArrayList<>())
                    .add(OrgJobLevelMapping.levelNode(l, channelNames.get(l.getChannelId()),
                            groupNames.get(l.getGroupId())));
        }
        List<JobLevelChannelTreeView> out = new ArrayList<>();
        for (OrgJobChannelEntity c : channelQueryService.channelsSorted()) {
            if (channelId != null && !channelId.equals(c.getId())) {
                continue;
            }
            out.add(OrgJobLevelMapping.channelTree(c,
                    byChannel.getOrDefault(c.getId(), List.of())));
        }
        return out;
    }

    /** 职等候选 (原站 grade/list 恒回 1..100) */
    public List<Integer> gradeList() {
        return IntStream.rangeClosed(OrgConstants.JOB_GRADE_MIN, OrgConstants.JOB_GRADE_MAX)
                .boxed().toList();
    }

    /** 职等开关只读观测口 (原站 grade/status GET; 写口不可观测, 不做租户启停) */
    public JobGradeStatusView gradeStatus() {
        return new JobGradeStatusView(true, OrgConstants.JOB_GRADE_STATUS_MSG);
    }

    /** 职等占用分布 (原站 grade/used_list; groupId 可空, 空则 groupUsed=[]) */
    public JobGradeUsedView gradeUsed(String rawChannelId, String rawGroupId) {
        Long channelId = OrgIdUtils.parseOrNull(rawChannelId);
        OrgErrorCode.JOB_CHANNEL_NOT_FOUND.require(channelQueryService.findChannelOrNull(channelId));
        Long groupId = OrgIdUtils.parseOrNull(rawGroupId);
        Set<Integer> used = usedGrades(channelId);
        List<Integer> unused = gradeList().stream().filter(g -> !used.contains(g)).toList();
        List<Integer> groupUsed = groupId == null ? List.of() : usedGradesOfGroup(groupId);
        return new JobGradeUsedView(List.copyOf(used), unused, groupUsed);
    }

    /** 通道下已占用职等 (升序; 批量建级跳重与 used-list 共用) */
    public Set<Integer> usedGrades(Long channelId) {
        Set<Integer> out = new LinkedHashSet<>();
        for (OrgJobLevelEntity l : allSorted()) {
            if (channelId != null && channelId.equals(l.getChannelId()) && l.getGrade() != null) {
                out.add(l.getGrade());
            }
        }
        return out;
    }

    /** 单行 (可空语义方法: null = 不存在/已删) */
    public OrgJobLevelEntity findOrNull(Long id) {
        return id == null ? null : jobLevelMapper.selectById(id);
    }

    /** 全量未删行 (通道 + 职等 + id 升序) */
    public List<OrgJobLevelEntity> allSorted() {
        return jobLevelMapper.selectList(Wrappers.<OrgJobLevelEntity>lambdaQuery()
                .orderByAsc(OrgJobLevelEntity::getChannelId)
                .orderByAsc(OrgJobLevelEntity::getGrade)
                .orderByAsc(OrgJobLevelEntity::getId));
    }

    /** id → 职级名 映射 (岗位职级键拼名列用) */
    public Map<Long, String> nameById() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgJobLevelEntity l : allSorted()) {
            out.put(l.getId(), OaTexts.text(l.getName()));
        }
        return out;
    }

    /** 行集 → 视图 (名称一次反查) */
    public List<JobLevelView> toViews(List<OrgJobLevelEntity> rows) {
        Map<Long, String> channelNames = channelQueryService.channelNameById();
        Map<Long, String> groupNames = channelQueryService.groupNameById();
        return rows.stream().map(l -> OrgJobLevelMapping.levelView(l,
                channelNames.get(l.getChannelId()), groupNames.get(l.getGroupId()))).toList();
    }

    /** 单行视图 (写端点回读; 调用方保证行存在) */
    public JobLevelView toView(OrgJobLevelEntity row) {
        return toViews(List.of(row)).get(0);
    }

    /** 分组下已占用职等 (升序) */
    private List<Integer> usedGradesOfGroup(Long groupId) {
        Set<Integer> out = new LinkedHashSet<>();
        for (OrgJobLevelEntity l : allSorted()) {
            if (groupId.equals(l.getGroupId()) && l.getGrade() != null) {
                out.add(l.getGrade());
            }
        }
        return List.copyOf(out);
    }
}
