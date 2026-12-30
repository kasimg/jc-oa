package com.jc.oa.hros.recruitment.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.RecruitmentErrorCode;
import com.jc.oa.hros.recruitment.dto.RecruitmentIdRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentOfferReplyRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentOfferSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentOfferView;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentOfferEntity;
import com.jc.oa.hros.recruitment.enums.RecruitmentOfferStatusEnum;
import com.jc.oa.hros.recruitment.enums.RecruitmentStageEnum;
import com.jc.oa.hros.recruitment.factory.RecruitmentOfferFactory;
import com.jc.oa.hros.recruitment.mapper.RecruitmentOfferMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Offer 写服务: 签发/编辑 (草稿窗口)、发送、接受、拒绝、撤回。
 * 联动口径〔自研定案, 原站 Offer 单发/详情/重发/撤回端点未取证 recruitment.md §3.4〕:
 * ① 新建只许 50 录用档候选人 (REC-1071, 候选人查无 REC-1010), 一人同时至多一张有效 offer
 *   (待发/已发待接受占位, REC-1072 + partial unique 兜底); 终局行与软删行不占位,
 *   撤回后重新签发 = 新行 (原站「重发」的等价形态, 不建 parent 链);
 * ② 编辑只许待发草稿, 且不换候选人挂靠 (内容随签发定稿, 换人须撤回重签)、不碰状态与发出时间;
 *   已发待接受文案已触达候选人, 不可静默改 (REC-1075);
 * ③ 动作状态机: send 只从待发 (落 sent_at = OaTime.now 单点); accept/decline 只从已发待接受
 *   (opinion = 候选人回复意见留痕位, 照面试 finish 口径); withdraw 从待发或已发待接受;
 *   非法动作一律显式拒 REC-1076, 终局态 (已接受/已拒绝/已撤回) 定格不可再变;
 * ④ 已接受 Offer 是候选人 50→53 已入职跃迁的前置闸证据 (闸在 candidate/transition, REC-1077;
 *   50→54 放弃不设闸)。Offer 模板渲染/邮件短信触达/候选人门户自助回执不做 (后置登记)。
 */
@Service
@RequiredArgsConstructor
public class RecruitmentOfferWriteService {

    private final RecruitmentOfferMapper offerMapper;
    private final RecruitmentOfferQueryService offerQueryService;
    private final RecruitmentQueryService queryService;
    private final RecruitmentOfferFactory offerFactory;

    /** 新增/编辑合一: id 空 = 签发草稿 (恒 1 待发); 编辑仅待发窗口且只改内容列; 回显详情 */
    @Transactional
    public RecruitmentOfferView save(RecruitmentOfferSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        RecruitmentOfferEntity current = id == null ? null
                : RecruitmentErrorCode.OFFER_NOT_FOUND.require(offerQueryService.findOfferOrNull(id));
        RecruitmentOfferEntity entity = offerFactory.offer(req);
        if (current == null) {
            assertStageAllowsOffer(entity.getCandidateId());
            assertNoActiveOffer(entity.getCandidateId(), null);
            entity.setStatus(RecruitmentOfferStatusEnum.PENDING.code());
            offerMapper.insert(entity);
        } else {
            assertEditable(current);
            entity.setId(current.getId());
            entity.setStatus(current.getStatus());
            entity.setCandidateId(current.getCandidateId());
            offerMapper.updateById(entity);
        }
        return offerQueryService.offerDetail(entity.getId());
    }

    /** 发送: 待发 → 已发待接受 (落发出时间; 其余态拒 REC-1076) */
    @Transactional
    public RecruitmentOfferView send(RecruitmentIdRequest req) {
        RecruitmentOfferEntity offer = requireOffer(req.id());
        requireAction(offer, RecruitmentConstants.OFFER_ACTION_SEND, RecruitmentOfferStatusEnum.PENDING);
        offer.setStatus(RecruitmentOfferStatusEnum.SENT.code());
        offer.setSentAt(OaTime.now());
        offerMapper.updateById(offer);
        return offerQueryService.offerDetail(offer.getId());
    }

    /** 接受: 已发待接受 → 已接受 (终局定格; opinion 可空 = 回复意见留痕) */
    @Transactional
    public RecruitmentOfferView accept(RecruitmentOfferReplyRequest req) {
        return reply(req, RecruitmentConstants.OFFER_ACTION_ACCEPT, RecruitmentOfferStatusEnum.ACCEPTED);
    }

    /** 拒绝: 已发待接受 → 已拒绝 (终局定格; opinion = 拒绝动因留痕位) */
    @Transactional
    public RecruitmentOfferView decline(RecruitmentOfferReplyRequest req) {
        return reply(req, RecruitmentConstants.OFFER_ACTION_DECLINE, RecruitmentOfferStatusEnum.DECLINED);
    }

    /** 撤回: 待发或已发待接受 → 已撤回 (终局定格, 释放「一人一张有效」占位, 之后可再签新 Offer) */
    @Transactional
    public RecruitmentOfferView withdraw(RecruitmentIdRequest req) {
        RecruitmentOfferEntity offer = requireOffer(req.id());
        requireAction(offer, RecruitmentConstants.OFFER_ACTION_WITHDRAW,
                RecruitmentOfferStatusEnum.PENDING, RecruitmentOfferStatusEnum.SENT);
        offer.setStatus(RecruitmentOfferStatusEnum.WITHDRAWN.code());
        offerMapper.updateById(offer);
        return offerQueryService.offerDetail(offer.getId());
    }

    /** accept/decline 共用: 源态闸 (只从已发待接受) → 落终态 + 回复意见 */
    private RecruitmentOfferView reply(RecruitmentOfferReplyRequest req, String action,
            RecruitmentOfferStatusEnum target) {
        RecruitmentOfferEntity offer = requireOffer(req.id());
        requireAction(offer, action, RecruitmentOfferStatusEnum.SENT);
        offer.setStatus(target.code());
        offer.setOpinion(OaTexts.blankToNull(OaTexts.trim(req.opinion())));
        offerMapper.updateById(offer);
        return offerQueryService.offerDetail(offer.getId());
    }

    /** 单行 Offer (写侧入口: 非数字/查无 REC-1070) */
    private RecruitmentOfferEntity requireOffer(String rawId) {
        return RecruitmentErrorCode.OFFER_NOT_FOUND.require(
                offerQueryService.findOfferOrNull(OrgIdUtils.parseOrNull(rawId)));
    }

    /** 签发档位闸: 候选人存在未删 (REC-1010) 且处于 50 录用档 (其余 REC-1071) */
    private void assertStageAllowsOffer(Long candidateId) {
        RecruitmentCandidateEntity candidate = RecruitmentErrorCode.CANDIDATE_NOT_FOUND
                .require(queryService.findCandidateOrNull(candidateId));
        if (RecruitmentStageEnum.ofCode(candidate.getStatus()) != RecruitmentStageEnum.HIRED_DECISION) {
            throw RecruitmentErrorCode.OFFER_STAGE_NOT_ALLOWED.of(
                    RecruitmentStageEnum.textOf(candidate.getStatus()));
        }
    }

    /** 一人一张有效 offer 查重 (REC-1072; partial unique 兜底, 编辑路径传 excludeId = 自身放行) */
    private void assertNoActiveOffer(Long candidateId, Long excludeId) {
        if (offerQueryService.activeOfferCount(candidateId, excludeId) > 0) {
            throw RecruitmentErrorCode.OFFER_ACTIVE_DUPLICATE.of();
        }
    }

    /** 编辑窗口闸: 只有待发草稿可改内容 (已发/终局拒 REC-1075〔自研定案: 已发文案已触达候选人〕) */
    private void assertEditable(RecruitmentOfferEntity offer) {
        RecruitmentOfferStatusEnum status = RecruitmentOfferStatusEnum.ofCode(offer.getStatus());
        if (status != RecruitmentOfferStatusEnum.PENDING) {
            throw RecruitmentErrorCode.OFFER_NOT_EDITABLE.of(
                    RecruitmentOfferStatusEnum.textOf(offer.getStatus()));
        }
    }

    /** 动作状态机闸: 当前态不在许可源态集显式拒 (REC-1076, 带原状态 + 动作词面出码) */
    private void requireAction(RecruitmentOfferEntity offer, String action,
            RecruitmentOfferStatusEnum... allowed) {
        RecruitmentOfferStatusEnum current = RecruitmentOfferStatusEnum.ofCode(offer.getStatus());
        if (current == null || !List.of(allowed).contains(current)) {
            throw RecruitmentErrorCode.OFFER_ACTION_INVALID.of(
                    RecruitmentOfferStatusEnum.textOf(offer.getStatus()), action);
        }
    }
}
