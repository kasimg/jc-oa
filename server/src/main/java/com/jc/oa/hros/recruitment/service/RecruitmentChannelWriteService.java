package com.jc.oa.hros.recruitment.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.recruitment.RecruitmentErrorCode;
import com.jc.oa.hros.recruitment.dto.RecruitmentChannelSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentChannelView;
import com.jc.oa.hros.recruitment.dto.RecruitmentIdRequest;
import com.jc.oa.hros.recruitment.entity.RecruitmentChannelEntity;
import com.jc.oa.hros.recruitment.factory.RecruitmentFactory;
import com.jc.oa.hros.recruitment.mapper.RecruitmentChannelMapper;
import com.jc.oa.hros.recruitment.mapping.RecruitmentMapping;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 渠道写服务: 新增/编辑 + 删除守卫。
 * 渠道名未删行内唯一 (REC-1002, 编辑排除自身; DB partial unique 兜底);
 * 有未删候选人挂档不可删 (REC-1030) —— 一期不做「删渠道连带清候选人」,
 * 也不做原站 clean_up_records 清理链 (差异登记 recruitment.md 回填)。
 * 停用不拦既有候选人展示, 只拦候选人建档/换渠道挂入 (闸在 CandidateWriteService)。
 */
@Service
@RequiredArgsConstructor
public class RecruitmentChannelWriteService {

    private final RecruitmentChannelMapper channelMapper;
    private final RecruitmentQueryService queryService;
    private final RecruitmentFactory factory;

    /** 新增/编辑合一: id 空 = 插入; 回显渠道行 (含最新挂档数) */
    @Transactional
    public RecruitmentChannelView save(RecruitmentChannelSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        RecruitmentChannelEntity current = id == null ? null
                : RecruitmentErrorCode.CHANNEL_NOT_FOUND.require(queryService.findChannelOrNull(id));
        RecruitmentChannelEntity entity = factory.channel(req);
        assertNameUnique(entity.getName(), current);
        if (current == null) {
            channelMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            channelMapper.updateById(entity);
        }
        return RecruitmentMapping.channelView(entity,
                queryService.channelCandidateCount(entity.getId()));
    }

    /** 删除守卫: 仍有未删候选人挂档不可删 (REC-1030); 查无/非数字 id REC-1001; 逻辑删 */
    @Transactional
    public void delete(RecruitmentIdRequest req) {
        RecruitmentChannelEntity channel = RecruitmentErrorCode.CHANNEL_NOT_FOUND.require(
                queryService.findChannelOrNull(OrgIdUtils.parseOrNull(req.id())));
        if (queryService.channelCandidateCount(channel.getId()) > 0) {
            throw RecruitmentErrorCode.CHANNEL_HAS_CANDIDATES.of();
        }
        channelMapper.deleteById(channel.getId());
    }

    /** 渠道名未删行内唯一, 编辑排除自身 (REC-1002) */
    private void assertNameUnique(String name, RecruitmentChannelEntity self) {
        if (!OaTexts.hasText(name)) {
            return;
        }
        RecruitmentChannelEntity hit = channelMapper.selectOne(Wrappers.<RecruitmentChannelEntity>lambdaQuery()
                .eq(RecruitmentChannelEntity::getName, name)
                .ne(self != null, RecruitmentChannelEntity::getId, self == null ? null : self.getId())
                .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            throw RecruitmentErrorCode.CHANNEL_NAME_DUPLICATE.of(name);
        }
    }
}
