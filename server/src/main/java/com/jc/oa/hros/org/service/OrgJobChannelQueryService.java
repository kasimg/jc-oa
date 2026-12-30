package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.dto.JobChannelView;
import com.jc.oa.hros.org.dto.JobGroupView;
import com.jc.oa.hros.org.entity.OrgJobChannelEntity;
import com.jc.oa.hros.org.entity.OrgJobGroupEntity;
import com.jc.oa.hros.org.entity.OrgJobLevelEntity;
import com.jc.oa.hros.org.mapper.OrgJobChannelMapper;
import com.jc.oa.hros.org.mapper.OrgJobGroupMapper;
import com.jc.oa.hros.org.mapper.OrgJobLevelMapper;
import com.jc.oa.hros.org.mapping.OrgJobLevelMapping;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 职级通道/分组读服务: 通道列表带现数 currentLevelCount、分组列表带通道名;
 * 同时给职级侧提供名称反查与单行查询 (同域内跨服务只读复用)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgJobChannelQueryService {

    private final OrgJobChannelMapper channelMapper;
    private final OrgJobGroupMapper groupMapper;
    private final OrgJobLevelMapper levelMapper;

    /** GET /api/org/job-channels 行集 (sort 升序 + id 稳定) */
    public List<JobChannelView> channelList() {
        Map<Long, Long> counts = levelCountByChannel();
        return channelsSorted().stream()
                .map(c -> OrgJobLevelMapping.channelView(c,
                        counts.getOrDefault(c.getId(), 0L).intValue()))
                .toList();
    }

    /** GET /api/org/job-groups 行集 (全量分组带通道名) */
    public List<JobGroupView> groupList() {
        Map<Long, String> channelNames = channelNameById();
        return groupsSorted().stream()
                .map(g -> OrgJobLevelMapping.groupView(g, channelNames.get(g.getSupChannelId())))
                .toList();
    }

    /** 通道 id → 名称 (职级视图拼名用) */
    Map<Long, String> channelNameById() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgJobChannelEntity c : channelsSorted()) {
            out.put(c.getId(), OaTexts.text(c.getName()));
        }
        return out;
    }

    /** 分组 id → 名称 */
    Map<Long, String> groupNameById() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgJobGroupEntity g : groupsSorted()) {
            out.put(g.getId(), OaTexts.text(g.getName()));
        }
        return out;
    }

    /** 单通道 (可空语义方法: null = 不存在/已删) */
    public OrgJobChannelEntity findChannelOrNull(Long id) {
        return id == null ? null : channelMapper.selectById(id);
    }

    /** 按名称查通道 (旧「序列名」兼容入口用; 可空语义) */
    public OrgJobChannelEntity findChannelByNameOrNull(String name) {
        String value = OaTexts.text(OaTexts.trim(name));
        if (!OaTexts.hasText(value)) {
            return null;
        }
        return channelMapper.selectOne(Wrappers.<OrgJobChannelEntity>lambdaQuery()
                .eq(OrgJobChannelEntity::getName, value).last(OaConstants.SQL_LIMIT_ONE));
    }

    /** 单分组 (可空语义方法) */
    public OrgJobGroupEntity findGroupOrNull(Long id) {
        return id == null ? null : groupMapper.selectById(id);
    }

    /** 分组是否属于指定通道 (写侧归属校验用) */
    public static boolean belongsTo(OrgJobGroupEntity group, Long channelId) {
        return group != null && channelId != null && channelId.equals(group.getSupChannelId());
    }

    public List<OrgJobChannelEntity> channelsSorted() {
        return channelMapper.selectList(Wrappers.<OrgJobChannelEntity>lambdaQuery()
                .orderByAsc(OrgJobChannelEntity::getSort)
                .orderByAsc(OrgJobChannelEntity::getId));
    }

    public List<OrgJobGroupEntity> groupsSorted() {
        return groupMapper.selectList(Wrappers.<OrgJobGroupEntity>lambdaQuery()
                .orderByAsc(OrgJobGroupEntity::getSupChannelId)
                .orderByAsc(OrgJobGroupEntity::getSort)
                .orderByAsc(OrgJobGroupEntity::getId));
    }

    /** 通道 → 未删职级数 (currentLevelCount 单源) */
    private Map<Long, Long> levelCountByChannel() {
        return levelMapper.selectList(Wrappers.<OrgJobLevelEntity>lambdaQuery()
                        .select(OrgJobLevelEntity::getChannelId))
                .stream()
                .filter(l -> l.getChannelId() != null)
                .collect(Collectors.groupingBy(OrgJobLevelEntity::getChannelId, Collectors.counting()));
    }
}
