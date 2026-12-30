package com.jc.oa.hros.recruitment.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.recruitment.RecruitmentErrorCode;
import com.jc.oa.hros.recruitment.dto.RecruitmentIdRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobView;
import com.jc.oa.hros.recruitment.entity.RecruitmentJobEntity;
import com.jc.oa.hros.recruitment.factory.RecruitmentFactory;
import com.jc.oa.hros.recruitment.mapper.RecruitmentJobMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentPositionRefMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 招聘职位写服务: 扩展档新增/编辑、在招开关 toggle、删除守卫。
 * 岗位存在性走本域 RecruitmentPositionRefMapper 只读反查 (REC-1051, 禁碰 org 域 mapper/entity);
 * 一岗位一条在招记录 (REC-1052, 编辑排除自身 + DB partial unique 兜底);
 * 投放渠道逐个校验未删 (REC-1056);
 * recruiting 只经 toggle 改 —— save 全量覆盖台账字段但不碰开关
 * (同「候选人档位只经 transition」与「渠道启停只经 save 携带」之间的第三种纪律, 因本域开关带联动闸)。
 * 删除守卫: 该岗位仍有未删候选人挂档不可删 (REC-1054) —— 〔自研定案〕原站 batch_delete 行为未取证。
 */
@Service
@RequiredArgsConstructor
public class RecruitmentJobWriteService {

    private final RecruitmentJobMapper jobMapper;
    private final RecruitmentJobQueryService jobQueryService;
    private final RecruitmentQueryService queryService;
    private final RecruitmentFactory factory;

    /** 新增/编辑合一: id 空 = 新增 (recruiting 走 DB 默认 TRUE); 回显职位详情 (含已投候选人数) */
    @Transactional
    public RecruitmentJobView save(RecruitmentJobSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        RecruitmentJobEntity current = id == null ? null
                : RecruitmentErrorCode.JOB_NOT_FOUND.require(jobQueryService.findJobEntityOrNull(id));
        Long positionId = factory.requireId(req.positionId());
        RecruitmentPositionRefMapper.PositionRow position = RecruitmentErrorCode.JOB_POSITION_UNAVAILABLE
                .require(jobQueryService.findPositionOrNull(positionId));
        RecruitmentJobEntity entity = factory.job(req, position.name());
        assertPositionFree(positionId, current);
        assertChannelsExist(req.channelIds());
        if (current == null) {
            jobMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            entity.setRecruiting(current.getRecruiting());
            jobMapper.updateById(entity);
        }
        return jobQueryService.jobDetail(entity.getId());
    }

    /** 开/关招聘: 翻转 recruiting 单列 (停招后候选人不可新挂 REC-1055, 既有挂档不清退) */
    @Transactional
    public RecruitmentJobView toggle(RecruitmentIdRequest req) {
        RecruitmentJobEntity job = RecruitmentErrorCode.JOB_NOT_FOUND.require(
                jobQueryService.findJobEntityOrNull(OrgIdUtils.parseOrNull(req.id())));
        job.setRecruiting(!Boolean.TRUE.equals(job.getRecruiting()));
        jobMapper.updateById(job);
        return jobQueryService.jobDetail(job.getId());
    }

    /** 删除: 软删职位 (查无/非数字 id REC-1050); 有候选人挂档不可删 REC-1054 */
    @Transactional
    public void delete(RecruitmentIdRequest req) {
        RecruitmentJobEntity job = RecruitmentErrorCode.JOB_NOT_FOUND.require(
                jobQueryService.findJobEntityOrNull(OrgIdUtils.parseOrNull(req.id())));
        if (jobQueryService.candidateCount(job.getPositionId()) > 0) {
            throw RecruitmentErrorCode.JOB_HAS_CANDIDATES.of();
        }
        jobMapper.deleteById(job.getId());
    }

    /** 岗位存在性复用校验: 同一岗位只一条在招记录, 编辑排除自身 (REC-1052) */
    private void assertPositionFree(Long positionId, RecruitmentJobEntity self) {
        RecruitmentJobEntity hit = jobMapper.selectOne(Wrappers.<RecruitmentJobEntity>lambdaQuery()
                .eq(RecruitmentJobEntity::getPositionId, positionId)
                .ne(self != null, RecruitmentJobEntity::getId, self == null ? null : self.getId())
                .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            RecruitmentPositionRefMapper.PositionRow position =
                    jobQueryService.findPositionOrNull(positionId);
            throw RecruitmentErrorCode.JOB_POSITION_DUPLICATE.of(
                    position == null ? null : position.name());
        }
    }

    /** 投放渠道 id 逐个存在且未删 (REC-1056; 停用渠道允许挂 —— 快照是「曾投渠道」展示位〔自研定案〕) */
    private void assertChannelsExist(List<String> rawIds) {
        for (String raw : (rawIds == null ? List.<String>of() : rawIds)) {
            Long id = OrgIdUtils.parseOrNull(raw);
            if (id == null || queryService.findChannelOrNull(id) == null) {
                throw RecruitmentErrorCode.JOB_CHANNEL_INVALID.of(OaTexts.text(raw));
            }
        }
    }
}
