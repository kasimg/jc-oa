package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.JobChannelSaveRequest;
import com.jc.oa.hros.org.dto.JobChannelView;
import com.jc.oa.hros.org.dto.JobGroupSaveRequest;
import com.jc.oa.hros.org.dto.JobGroupView;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.entity.OrgJobChannelEntity;
import com.jc.oa.hros.org.entity.OrgJobGroupEntity;
import com.jc.oa.hros.org.entity.OrgJobLevelEntity;
import com.jc.oa.hros.org.factory.OrgJobLevelFactory;
import com.jc.oa.hros.org.mapper.OrgJobChannelMapper;
import com.jc.oa.hros.org.mapper.OrgJobGroupMapper;
import com.jc.oa.hros.org.mapper.OrgJobLevelMapper;
import com.jc.oa.hros.org.mapping.OrgJobLevelMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 职级通道/分组写服务: 新增 (名称唯一)、删除 (有下级即拒)。
 * 原站删除语义未观测, 沙箱按引用保护: 通道有分组或职级、分组有职级一律拦截。
 */
@Service
@RequiredArgsConstructor
public class OrgJobChannelWriteService {

    private final OrgJobChannelMapper channelMapper;
    private final OrgJobGroupMapper groupMapper;
    private final OrgJobLevelMapper levelMapper;
    private final OrgJobChannelQueryService queryService;
    private final OrgJobLevelFactory factory;

    /** 新增通道 (is_group 不约束, sort 缺省 99) */
    @Transactional
    public JobChannelView addChannel(JobChannelSaveRequest req) {
        String name = OaTexts.text(OaTexts.trim(req.name()));
        assertChannelNameUnique(name);
        OrgJobChannelEntity entity = factory.channel(req);
        channelMapper.insert(entity);
        return OrgJobLevelMapping.channelView(entity, 0);
    }

    /** 删除通道: 有分组或职级即拒 (ORG-1059) */
    @Transactional
    public void deleteChannel(OrgIdRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        OrgErrorCode.JOB_CHANNEL_NOT_FOUND.require(queryService.findChannelOrNull(id));
        long levels = levelMapper.selectCount(Wrappers.<OrgJobLevelEntity>lambdaQuery()
                .eq(OrgJobLevelEntity::getChannelId, id));
        long groups = groupMapper.selectCount(Wrappers.<OrgJobGroupEntity>lambdaQuery()
                .eq(OrgJobGroupEntity::getSupChannelId, id));
        if (levels > 0 || groups > 0) {
            throw OrgErrorCode.JOB_CHANNEL_HAS_CHILDREN.of();
        }
        channelMapper.deleteById(id);
    }

    /** 新增分组 (所属通道必须存在; 同通道内名称唯一) */
    @Transactional
    public JobGroupView addGroup(JobGroupSaveRequest req) {
        Long channelId = OrgIdUtils.parseOrNull(req.supChannelId());
        OrgJobChannelEntity channel = OrgErrorCode.JOB_CHANNEL_NOT_FOUND.require(
                queryService.findChannelOrNull(channelId));
        String name = OaTexts.text(OaTexts.trim(req.name()));
        if (groupMapper.selectCount(Wrappers.<OrgJobGroupEntity>lambdaQuery()
                .eq(OrgJobGroupEntity::getSupChannelId, channelId)
                .eq(OrgJobGroupEntity::getName, name)) > 0) {
            throw OrgErrorCode.JOB_GROUP_NAME_EXISTS.of();
        }
        OrgJobGroupEntity entity = factory.group(req, channelId);
        groupMapper.insert(entity);
        return OrgJobLevelMapping.groupView(entity, channel.getName());
    }

    /** 删除分组: 有职级挂靠即拒 (ORG-1062) */
    @Transactional
    public void deleteGroup(OrgIdRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        OrgErrorCode.JOB_GROUP_NOT_FOUND.require(queryService.findGroupOrNull(id));
        if (levelMapper.selectCount(Wrappers.<OrgJobLevelEntity>lambdaQuery()
                .eq(OrgJobLevelEntity::getGroupId, id)) > 0) {
            throw OrgErrorCode.JOB_GROUP_HAS_LEVELS.of();
        }
        groupMapper.deleteById(id);
    }

    private void assertChannelNameUnique(String name) {
        if (channelMapper.selectCount(Wrappers.<OrgJobChannelEntity>lambdaQuery()
                .eq(OrgJobChannelEntity::getName, name)) > 0) {
            throw OrgErrorCode.JOB_CHANNEL_NAME_EXISTS.of(name);
        }
    }
}
