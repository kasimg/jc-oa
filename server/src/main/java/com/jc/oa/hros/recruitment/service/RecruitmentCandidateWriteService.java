package com.jc.oa.hros.recruitment.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.RecruitmentErrorCode;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateDetailView;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateTransitionRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentIdRequest;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentChannelEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentJobEntity;
import com.jc.oa.hros.recruitment.enums.RecruitmentStageEnum;
import com.jc.oa.hros.recruitment.factory.RecruitmentFactory;
import com.jc.oa.hros.recruitment.mapper.RecruitmentCandidateMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentPositionRefMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentStageLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 候选人写服务: 建档/编辑 (不碰状态列)、漏斗逐级流转 (单链状态机)、软删。
 * 建档恒落 30 待初筛并补一条 from NULL→30 留痕; 编辑仅改台账字段, 档位只经 transition 改。
 * 同渠道同手机未删行查重 (REC-1012, 编辑排除自身; DB partial unique 兜底);
 * 渠道停用拦新挂/换挂 (REC-1004)。状态机单源 RecruitmentStageEnum:
 * 终局不可逆 (REC-1022), 非许可跃迁含同档自跃拒 REC-1021, 非法码拒 REC-1020;
 * 每次成功流转 append 一行 stage_log (备注 = 淘汰/放弃动因留痕位)。
 * 职位挂靠闸 (V114 深化第一刀, 可空增量): positionId 未传 = 不动原挂靠;
 * 传值则岗位须存在于 org (REC-1051)、有招聘扩展档 (REC-1057)、在招 (REC-1055, 原职位续编辑放行)。
 * 录用前置轻闸 (REC-1066): 40 面试中 → 50 录用 / 43 未录 须至少一场已完成面试
 * 〔自研定案: 原站 40→41→42→50 逐级链路本仓吞并为单跳, 用「已完成面试」补回被吞掉的实质约束〕。
 * 入职前置轻闸 (REC-1077, V116 深化第二刀): 50 录用 → 53 已入职 须存在已接受 Offer
 * (照 REC-1066 手法, Offer 是本仓八档单链外 51/52 两档语义的平行实体承载; 50→54 放弃不设闸)。
 */
@Service
@RequiredArgsConstructor
public class RecruitmentCandidateWriteService {

    private final RecruitmentCandidateMapper candidateMapper;
    private final RecruitmentStageLogMapper stageLogMapper;
    private final RecruitmentQueryService queryService;
    private final RecruitmentJobQueryService jobQueryService;
    private final RecruitmentInterviewQueryService interviewQueryService;
    private final RecruitmentOfferQueryService offerQueryService;
    private final RecruitmentFactory factory;

    /** 新增/编辑合一: id 空 = 建档 (30 待初筛 + 建档留痕行); 否则仅改台账字段, 状态列原样保留 */
    @Transactional
    public RecruitmentCandidateDetailView save(RecruitmentCandidateSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        RecruitmentCandidateEntity current = id == null ? null
                : RecruitmentErrorCode.CANDIDATE_NOT_FOUND.require(queryService.findCandidateOrNull(id));
        RecruitmentCandidateEntity entity = factory.candidate(req);
        assertChannelUsable(entity, current);
        assertPositionUsable(entity, current);
        assertNotDuplicate(entity, current);
        if (current == null) {
            entity.setStatus(RecruitmentStageEnum.SCREEN_PENDING.code());
            candidateMapper.insert(entity);
            stageLogMapper.insert(factory.stageLog(entity.getId(), null,
                    RecruitmentStageEnum.SCREEN_PENDING, RecruitmentConstants.STAGE_LOG_CREATE_REMARK));
        } else {
            entity.setId(current.getId());
            entity.setStatus(current.getStatus());
            candidateMapper.updateById(entity);
        }
        return queryService.candidateDetail(entity.getId());
    }

    /** 漏斗流转: 目标码闸 → 终局闸 → 单链许可闸 → 改状态 + append 留痕行; 回显详情 (含新轨迹) */
    @Transactional
    public RecruitmentCandidateDetailView transition(RecruitmentCandidateTransitionRequest req) {
        RecruitmentCandidateEntity candidate = RecruitmentErrorCode.CANDIDATE_NOT_FOUND.require(
                queryService.findCandidateOrNull(OrgIdUtils.parseOrNull(req.id())));
        RecruitmentStageEnum from = factory.requireStage(candidate.getStatus());
        RecruitmentStageEnum to = factory.requireStage(req.targetStatus());
        if (from.terminal()) {
            throw RecruitmentErrorCode.STAGE_TERMINAL.of(from.text());
        }
        if (!from.canMoveTo(to)) {
            throw RecruitmentErrorCode.TRANSITION_INVALID.of(from.text(), to.text());
        }
        assertInterviewDoneForDecision(from, to, candidate.getId());
        assertAcceptedOfferForOnboard(from, to, candidate.getId());
        candidate.setStatus(to.code());
        candidateMapper.updateById(candidate);
        stageLogMapper.insert(factory.stageLog(candidate.getId(), from.code(), to, req.remark()));
        return queryService.candidateDetail(candidate.getId());
    }

    /** 删除: 软删候选人 (留痕行随主档不可见, append-only 不物理清理); 查无/非数字 id REC-1010 */
    @Transactional
    public void delete(RecruitmentIdRequest req) {
        RecruitmentCandidateEntity candidate = RecruitmentErrorCode.CANDIDATE_NOT_FOUND.require(
                queryService.findCandidateOrNull(OrgIdUtils.parseOrNull(req.id())));
        candidateMapper.deleteById(candidate.getId());
    }

    /** 渠道闸: 存在未删 (REC-1001); 停用渠道拦「新挂/换挂」(REC-1004), 原渠道续编辑放行 */
    private void assertChannelUsable(RecruitmentCandidateEntity entity, RecruitmentCandidateEntity self) {
        RecruitmentChannelEntity channel = RecruitmentErrorCode.CHANNEL_NOT_FOUND
                .require(queryService.findChannelOrNull(entity.getChannelId()));
        boolean sameChannel = self != null && channel.getId().equals(self.getChannelId());
        if (!Boolean.TRUE.equals(channel.getEnabled()) && !sameChannel) {
            throw RecruitmentErrorCode.CHANNEL_DISABLED.of();
        }
    }

    /** 同渠道同手机未删行查重, 编辑排除自身 (REC-1012; 口径: 候选人=投递记录, 跨渠道不拦) */
    private void assertNotDuplicate(RecruitmentCandidateEntity entity, RecruitmentCandidateEntity self) {
        RecruitmentCandidateEntity hit = candidateMapper.selectOne(
                Wrappers.<RecruitmentCandidateEntity>lambdaQuery()
                        .eq(RecruitmentCandidateEntity::getChannelId, entity.getChannelId())
                        .eq(RecruitmentCandidateEntity::getMobile, entity.getMobile())
                        .ne(self != null, RecruitmentCandidateEntity::getId, self == null ? null : self.getId())
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            throw RecruitmentErrorCode.CANDIDATE_DUPLICATE.of(entity.getMobile());
        }
    }

    /**
     * 职位挂靠闸 (可空增量: 未传 positionId = 本次不动挂靠, 直接放行)。
     * 岗位存在性走本域 RefMapper (REC-1051) → 须有招聘扩展档 (REC-1057)
     * → 停招拦「新挂/换挂」(REC-1055), 原职位续编辑放行 (同停用渠道 REC-1004 口径)。
     */
    private void assertPositionUsable(RecruitmentCandidateEntity entity, RecruitmentCandidateEntity self) {
        Long positionId = entity.getPositionId();
        if (positionId == null) {
            return;
        }
        RecruitmentPositionRefMapper.PositionRow position = RecruitmentErrorCode.JOB_POSITION_UNAVAILABLE
                .require(jobQueryService.findPositionOrNull(positionId));
        RecruitmentJobEntity job = jobQueryService.findJobByPositionOrNull(positionId);
        if (job == null) {
            throw RecruitmentErrorCode.CANDIDATE_JOB_NOT_OPEN.of(position.name());
        }
        boolean samePosition = positionId.equals(self == null ? null : self.getPositionId());
        if (!Boolean.TRUE.equals(job.getRecruiting()) && !samePosition) {
            throw RecruitmentErrorCode.JOB_CLOSED.of();
        }
    }

    /** 录用/淘汰结论前置轻闸 (40 → 50/43 须至少一场已完成面试 REC-1066; 其余跃迁不查) */
    private void assertInterviewDoneForDecision(RecruitmentStageEnum from, RecruitmentStageEnum to,
            Long candidateId) {
        if (from != RecruitmentStageEnum.INTERVIEWING) {
            return;
        }
        if (to != RecruitmentStageEnum.HIRED_DECISION && to != RecruitmentStageEnum.INTERVIEW_REJECTED) {
            return;
        }
        if (interviewQueryService.doneInterviewCount(candidateId) == 0) {
            throw RecruitmentErrorCode.INTERVIEW_DONE_REQUIRED.of();
        }
    }

    /** 入职前置轻闸 (50 → 53 须存在已接受 Offer REC-1077, 照 REC-1066 手法; 50 → 54 放弃不设闸〔自研定案〕) */
    private void assertAcceptedOfferForOnboard(RecruitmentStageEnum from, RecruitmentStageEnum to,
            Long candidateId) {
        if (from != RecruitmentStageEnum.HIRED_DECISION || to != RecruitmentStageEnum.ONBOARDED) {
            return;
        }
        if (offerQueryService.acceptedOfferCount(candidateId) == 0) {
            throw RecruitmentErrorCode.OFFER_ACCEPTED_REQUIRED.of();
        }
    }
}
