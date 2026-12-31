package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalActRequest;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.dto.ApprovalDetailView;
import com.jc.oa.hros.approval.dto.ApprovalRejectRequest;
import com.jc.oa.hros.approval.dto.ApprovalResubmitRequest;
import com.jc.oa.hros.approval.dto.ApprovalUndoRequest;
import com.jc.oa.hros.approval.dto.ApprovalUrgeRequest;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.enums.ApprovalActionEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalSignModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalStatusEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalRejectedInput;
import com.jc.oa.hros.approval.event.ApprovalStepApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalSubmittedInput;
import com.jc.oa.hros.approval.event.ApprovalUndoneInput;
import com.jc.oa.hros.approval.factory.ApprovalFactory;
import com.jc.oa.hros.approval.mapper.ApprovalFormMapper;
import com.jc.oa.hros.approval.mapper.ApprovalStepMapper;
import com.jc.oa.hros.approval.service.ApprovalBackfillValidator.Backfill;
import com.jc.oa.hros.approval.service.support.ApprovalActSupport;
import com.jc.oa.hros.approval.service.support.ApprovalFormAdvanceSupport;
import com.jc.oa.hros.approval.util.ApprovalAttendanceMinutesUtils;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审批写服务: 发起 (路由解析 → 节点链物化 → 指针回填, 一事务) / 同意 (或签/会签推进) /
 * 驳回 / 撤销。V145 刀2 口径: ① 链来源二分 (命中路由 = 物化 / 无路由 = 请求自选链兜底);
 * ② 或签任一过、会签全员过; ③ 抄送 = 路由 cc ∪ 自选, 快照 cc_user_ids 并跨过通知;
 * ④ duration_hours apply 时折算 (路由条件与回写共用); ⑤ 终局同事务 publish 回写事件 +
 * 通知发起人。保留口径: 驳回即终局 (可重提新单 resubmit_from_id 留痕); 撤销仅发起人且未审前;
 * 审批动作只认节点应处理人, admin 不豁免。刀⑤ 起自助发起经本人闸 (跨域受控口免闸)。
 */
@Service
@RequiredArgsConstructor
public class ApprovalWriteService {

    private final ApprovalFormMapper formMapper;
    private final ApprovalStepMapper stepMapper;
    private final ApprovalQueryService queryService;
    private final ApprovalRouteResolveService routeResolver;
    private final ApprovalChainService chainService;
    private final ApprovalChainBuildService chainBuild;
    private final ApprovalAttendanceRuleValidator attendanceRuleValidator;
    private final ApprovalFactory factory;
    private final ApprovalCustomTypeValidator customTypeValidator;
    private final ApprovalInitiatorScopeValidator initiatorScopeValidator;
    private final ApprovalResignSelfValidator resignSelfValidator;
    private final ApprovalBackfillValidator backfillValidator;
    private final ApprovalFormAdvanceSupport advanceSupport;
    private final ApprovalNotifier notifier;
    private final ApplicationEventPublisher eventPublisher;

    /** 发起 (跨域受控口; 人事代发离职保留 D30): 闸 → 折算 → 路由 → 建单建链 → 通知首节点 */
    @Transactional
    public ApprovalDetailView apply(ApprovalApplyRequest req) {
        return launch(req, null, false, null);
    }

    @Transactional
    public ApprovalDetailView applySelf(ApprovalApplyRequest req) {
        return launch(req, null, true, null);
    }

    /** 管理员补录历史单 (企微导入试点 D4): 原申请人 + 原发起时间 + 批次标记, 闸在 BackfillValidator */
    @Transactional
    public ApprovalDetailView backfill(ApprovalApplyRequest req) {
        return launch(req, null, false, backfillValidator.check(req));
    }

    /** 发起内序: 同上 + 考勤规则闸 + 自助发起闸; resubmitFromId 非空 = 驳回单重提留痕;
     *  backfill 非空 = 管理员历史补录 (申请人/时刻取载荷, 今日考勤闸不重跑, 全链静默);
     *  回显详情携规则提示 */
    private ApprovalDetailView launch(ApprovalApplyRequest req, Long resubmitFromId,
            boolean selfApply, Backfill backfill) {
        Long applicant = backfill == null ? queryService.currentUserId() : backfill.applicantUserId();
        ApprovalFormEntity form = factory.form(req, applicant);
        if (resubmitFromId != null) { form.setResubmitFromId(resubmitFromId); }
        form.setDurationHours(chainService.resolveDuration(form, applicant));
        String hint = null;
        if (backfill == null) {
            if (selfApply) {
                resignSelfValidator.checkAndBind(form, applicant);
            }
            hint = attendanceRuleValidator.check(form, applicant);
        } else {
            // 补录单: 申请人即原本人 (离职照绑), 今日考勤规则不重跑; 分钟数照算落 ext 供审批回写
            resignSelfValidator.checkAndBind(form, applicant);
            form.setCreatedAt(backfill.applyTime());
            form.setImportBatch(backfill.batch());
            ApprovalAttendanceMinutesUtils.attach(form);
        }
        List<Long> choiceIds = factory.resolveApprovers(
                req.approverUserIds() == null ? List.of() : req.approverUserIds(),
                queryService.activeUserIds());
        List<Long> singleUserIds = factory.resolveApprovers(
                req.singleUserIds() == null ? List.of() : req.singleUserIds(),
                queryService.activeUserIds());
        List<Long> applicantCc = factory.resolveApprovers(
                req.ccUserIds() == null ? List.of() : req.ccUserIds(),
                queryService.activeUserIds());
        formMapper.insert(form);
        List<ApprovalStepEntity> chain = chainBuild.buildChain(form, applicant, choiceIds,
                singleUserIds, applicantCc);
        chain.forEach(stepMapper::insert);
        advanceSupport.pointToFirstApprover(form, chain);
        formMapper.updateById(form);
        eventPublisher.publishEvent(new ApprovalSubmittedInput(form.getId(), form.getFormType(),
                form.getApplicantUserId(), form.getExt(), form.getReason(), form.getAmount()));  // 刀2 五时点·提交 (重提同走 launch): 刀3 起报销 handler 订阅建镜像行
        notifier.submitted(form, advanceSupport.firstApproverIds(chain));
        return queryService.detail(form.getId(), hint);
    }

    /**
     * 同意: 当前节点 (current_seq 的审批行) 置 2 + 意见 → 节点完成判定 (或签任一/会签全员
     * / 依次单人) → 跨过后续抄送行 (通知) 推进到下一审批节点; 无下一节点 = 终局「已通过」
     * (publish 回写事件 + 通知发起人)。
     */
    @Transactional
    public ApprovalDetailView approve(ApprovalActRequest req) {
        ApprovalFormEntity form = ApprovalActSupport.requireActionableForUpdate(formMapper, req.id());
        List<ApprovalStepEntity> chain = queryService.stepsOf(form.getId());
        ApprovalStepEntity acted = ApprovalActSupport.requireCurrentApprover(form, chain,
                queryService.currentUserId());
        act(acted, ApprovalActionEnum.AGREE.code(), OaTexts.blankToNull(req.comment()));
        int signMode = acted.getSignMode() == null
                ? ApprovalSignModeEnum.SEQUENCE.code() : acted.getSignMode();
        if (signMode == ApprovalSignModeEnum.ANY.code()) {
            chainService.followSign(chain, acted, queryService::nicknameOf);
            chain.forEach(stepMapper::updateById);
        }
        if (!chainService.nodeComplete(chain, acted.getSeq(), signMode)) {
            formMapper.updateById(advanceSupport.pointerRefresh(form));
            return queryService.detail(form.getId());
        }
        Integer nextSeq = chainService.nextApproverSeq(chain, acted.getSeq());
        if (nextSeq == null) {
            // 终局也要发跨过抄送通知 (2026-10-29 槽 1 实测逮住): 通知原来只算「当前节点到下一
            // 审批节点之间」的 cc 行, 「审批人后面挂抄送」这个最常见形态直达终局时整段被跳过;
            // toSeq 传 null = 算到链尾, 与中间形态同一份 crossed 口径
            notifier.crossed(form, chainService.ccIdsBetween(chain, acted.getSeq(), null));
            advanceSupport.terminate(form, ApprovalStatusEnum.APPROVED.code(), null);
            publishApproved(form);
            notifier.finished(form, true);
            return queryService.detail(form.getId());
        }
        notifier.crossed(form, chainService.ccIdsBetween(chain, acted.getSeq(), nextSeq));
        form.setCurrentSeq(nextSeq);
        ApprovalActSupport.pointerToSeq(form, chain, nextSeq);
        formMapper.updateById(form);
        eventPublisher.publishEvent(new ApprovalStepApprovedInput(form.getId(),
                form.getFormType(), form.getApplicantUserId(), acted.getSeq(),
                form.getExt()));  // 刀2 五时点·中间节点通过 (会签未完不发): seq = 刚通过节点序
        notifier.advanced(form, chainService.approverIdsAt(chain, nextSeq));
        return queryService.detail(form.getId());
    }

    /** 驳回: 意见必填 (APR-1050 双钉) → 节点置 3, 单据终局「已驳回」+ 通知发起人 */
    @Transactional
    public ApprovalDetailView reject(ApprovalRejectRequest req) {
        if (!OaTexts.hasText(req.comment())) {
            throw ApprovalErrorCode.COMMENT_REQUIRED.of();
        }
        ApprovalFormEntity form = ApprovalActSupport.requireActionableForUpdate(formMapper, req.id());
        List<ApprovalStepEntity> chain = queryService.stepsOf(form.getId());
        ApprovalStepEntity acted = ApprovalActSupport.requireCurrentApprover(form, chain,
                queryService.currentUserId());
        act(acted, ApprovalActionEnum.REFUSE.code(), OaTexts.text(OaTexts.trim(req.comment())));
        advanceSupport.terminate(form, ApprovalStatusEnum.REJECTED.code(), null);
        publishRejected(form, req.comment());
        notifier.finished(form, false);
        return queryService.detail(form.getId());
    }

    /** 撤销: 仅发起人 (APR-1040) + 审批中 (APR-1032) + 未审前 (APR-1041); 链原样留痕 */
    @Transactional
    public ApprovalDetailView undo(ApprovalUndoRequest req) {
        ApprovalFormEntity form = ApprovalActSupport.requireActionableForUpdate(formMapper, req.id());
        Long me = queryService.currentUserId();
        if (me == null || !me.equals(form.getApplicantUserId())) {
            throw ApprovalErrorCode.UNDO_NOT_APPLICANT.of();
        }
        if (chainService.hasAnyAction(form.getId())) {
            throw ApprovalErrorCode.UNDO_AFTER_ACTED.of();
        }
        advanceSupport.terminate(form, ApprovalStatusEnum.CANCELLED.code(), OaTexts.blankToNull(req.reason()));
        eventPublisher.publishEvent(new ApprovalUndoneInput(form.getId(), form.getFormType(),
                form.getApplicantUserId(), form.getExt()));  // 刀2 五时点·撤销 (仅发起人未审前)
        return queryService.detail(form.getId());
    }

    /**
     * 催办 (V162): 仅发起人 (APR-1089) + 审批中; 当前节点未处理审批行每人一条站内信
     * (留痕即 sys_message 落库), 无待处理人 APR-1090。节流/SLA 时长后置 (登记不做)。
     */
    @Transactional
    public int urge(ApprovalUrgeRequest req) {
        ApprovalFormEntity form = ApprovalActSupport.requireActionable(queryService, req.id());
        Long me = queryService.currentUserId();
        if (me == null || !me.equals(form.getApplicantUserId())) {
            throw ApprovalErrorCode.URGE_NOT_APPLICANT.of();
        }
        Integer seq = form.getCurrentSeq();
        List<ApprovalStepEntity> chain = queryService.stepsOf(form.getId());
        List<Long> receivers = seq == null ? List.of() : chain.stream()
                .filter(s -> s.getNodeKind() != null
                        && s.getNodeKind() == ApprovalNodeKindEnum.APPROVER.code())
                .filter(s -> seq.equals(s.getSeq()))
                .filter(s -> s.getAction() == null)
                .map(ApprovalStepEntity::getApproverUserId)
                .distinct()
                .toList();
        if (receivers.isEmpty()) {
            throw ApprovalErrorCode.URGE_NO_PENDING.of();
        }
        notifier.urged(form, receivers);
        return receivers.size();
    }

    /** 重提 (V162): 仅发起人 + 仅已驳回 + 类型未停发 + 发起节点放行; 新单指回旧单 */
    @Transactional
    public ApprovalDetailView resubmit(ApprovalResubmitRequest req) {
        ApprovalFormEntity old = ApprovalErrorCode.FORM_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(req.id())));
        Long me = queryService.currentUserId();
        if (me == null || !me.equals(old.getApplicantUserId())) {
            throw ApprovalErrorCode.RESUBMIT_NOT_APPLICANT.of();
        }
        if (ApprovalStatusEnum.ofCode(old.getStatus()) != ApprovalStatusEnum.REJECTED) {
            throw ApprovalErrorCode.RESUBMIT_NOT_REJECTED.of(
                    ApprovalStatusEnum.textOf(old.getStatus()));
        }
        customTypeValidator.checkApplyHidden(old.getFormType());
        initiatorScopeValidator.checkCurrentUserAllowed(old.getFormType());
        return launch(new ApprovalApplyRequest(old.getFormType(), req.approverUserIds(),
                req.singleUserIds(), req.reason(), req.startDate(), req.endDate(),
                req.leaveType(), req.startSlot(), req.endSlot(), req.ccUserIds(), req.ext(),
                req.amount(), req.attachments(), null, null, null),
                old.getId(), true, null);
    }

    // ==== 推进侧辅助 ====

    /** 节点动作落库 (动作即节点终态, 不可改; acted_at 服务端时钟单源 OaTime) */
    private void act(ApprovalStepEntity step, int action, String comment) {
        step.setAction(action);
        step.setComment(comment);
        step.setActedAt(OaTime.now());
        stepMapper.updateById(step);
    }

    /** 整单驳回事件 (V159 同事务发布; 消费方薪酬发放批 2→4、刀3 报销回写携驳回意见) */
    private void publishRejected(ApprovalFormEntity form, String comment) {
        eventPublisher.publishEvent(new ApprovalRejectedInput(form.getId(), form.getFormType(),
                form.getApplicantUserId(), form.getExt(), OaTexts.text(OaTexts.trim(comment))));
    }

    /** 整单通过事件 (同事务发布; 消费方 attendance 回写监听器) */
    private void publishApproved(ApprovalFormEntity form) {
        eventPublisher.publishEvent(new ApprovalApprovedInput(form.getId(), form.getFormType(),
                form.getApplicantUserId(), form.getLeaveType(), form.getStartSlot(),
                form.getEndSlot(), iso(form.getStartDate()), iso(form.getEndDate()),
                form.getDurationHours(), form.getExt(),
                queryService.nicknameOf(form.getApplicantUserId())));
    }

    private static String iso(LocalDate date) {
        return date == null ? null : date.toString();
    }
}