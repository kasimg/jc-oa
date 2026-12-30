package com.jc.oa.demand.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.DemandErrorCode;
import com.jc.oa.demand.dto.DemandCommentRequest;
import com.jc.oa.demand.dto.DemandCreateRequest;
import com.jc.oa.demand.dto.DemandEditRequest;
import com.jc.oa.demand.dto.DemandFinishRequest;
import com.jc.oa.demand.dto.DemandProxyCreateRequest;
import com.jc.oa.demand.dto.DemandReasonRequest;
import com.jc.oa.demand.dto.DemandReassignRequest;
import com.jc.oa.demand.dto.DemandVerifyRequest;
import com.jc.oa.demand.dto.DemandView;
import com.jc.oa.demand.entity.DemandMainEntity;
import com.jc.oa.demand.enums.DemandLogActionEnum;
import com.jc.oa.demand.enums.DemandStatusEnum;
import com.jc.oa.demand.factory.DemandFactory;
import com.jc.oa.demand.mapper.DemandCommentMapper;
import com.jc.oa.demand.mapper.DemandLogMapper;
import com.jc.oa.demand.mapper.DemandMainMapper;
import com.jc.oa.demand.mapper.DemandUserRefMapper;
import com.jc.oa.demand.mapping.DemandMapping;
import java.time.LocalDateTime;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * 需求管理写服务: 状态机六条合法迁移 + 当事人闸 + 流水 (每次成功迁移恰一行)。
 *
 * <p>并发防双迁移 = 条件更新 (WHERE id=? AND status=from) 后按 0 行重读最新状态出码
 * (终态 1010 / 其余 1002); 一次动作 = 一个事务, 任一步失败全回滚不落半行。admin 旁路
 * 认定 = 管理点 demand.manage (切片2 「全部」同口径), 流水 admin_override=true;
 * 不代填评价 —— 强制完成评分列全空。单号撞唯一由存档点回滚重取 (上限 CODE_RETRY)。
 * 动作: submit/edit/cancel/comment/proxy_create + accept/reject/finish/return/verify/force_finish/reassign。</p>
 */
@Service
@RequiredArgsConstructor
public class DemandWriteService {

    private final DemandMainMapper mainMapper;
    private final DemandLogMapper logMapper;
    private final DemandCommentMapper commentMapper;
    private final DemandValidator validator;
    private final DemandFactory factory;
    private final DemandNotifier notifier;
    private final PointGate points;

    @Transactional
    public DemandView create(DemandCreateRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandUserRefMapper.PersonRow handler = validator.handler(req.handlerId());
        DemandMainEntity entity = factory.created(actor.userId(), DemandFactory.nameOf(actor),
                handler, validator.form(req), false);
        insertWithRetry(entity);
        logMapper.insert(factory.log(entity.getId(), DemandLogActionEnum.SUBMIT, null,
                DemandStatusEnum.PENDING.code(), actor, false, null));
        notifier.submitted(entity);
        return row(entity);
    }

    @Transactional
    public DemandView edit(DemandEditRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity current = load(req.id());
        validator.requireEditable(current, actor.userId());
        DemandValidator.Form form = validator.form(req);
        int rows = mainMapper.update(null, Wrappers.<DemandMainEntity>lambdaUpdate()
                .set(DemandMainEntity::getTitle, form.title()).set(DemandMainEntity::getDescription, form.description())
                .set(DemandMainEntity::getCategory, form.category()).set(DemandMainEntity::getPriority, form.priority())
                .set(DemandMainEntity::getDueDate, form.dueDate())
                .set(DemandMainEntity::getAttachments, DemandFactory.attachmentsJson(form.attachments()))
                .eq(DemandMainEntity::getId, current.getId())
                .eq(DemandMainEntity::getStatus, DemandStatusEnum.PENDING.code()));
        validator.requireEdited(rows, mainMapper, current.getId(), actor.userId());
        return notified(current, DemandLogActionEnum.EDIT, null, null, actor, false, null,
                fresh -> { });
    }

    @Transactional
    public DemandView cancel(DemandReasonRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity current = load(req.id());
        boolean override = validator.gateSubmitterOrManager(current, DemandStatusEnum.PENDING,
                actor.userId(), manager());
        String reason = validator.reason(req.reason());
        int rows = mainMapper.update(null, Wrappers.<DemandMainEntity>lambdaUpdate()
                .set(DemandMainEntity::getStatus, DemandStatusEnum.CANCELLED.code()).set(DemandMainEntity::getCloseReason, reason)
                .eq(DemandMainEntity::getId, current.getId())
                .eq(DemandMainEntity::getStatus, DemandStatusEnum.PENDING.code()));
        validator.requireUpdated(rows, mainMapper, current.getId(), DemandStatusEnum.PENDING);
        return notified(current, DemandLogActionEnum.CANCEL, DemandStatusEnum.PENDING.code(),
                DemandStatusEnum.CANCELLED.code(), actor, override, reason, fresh -> { });
    }

    @Transactional
    public DemandView accept(DemandReasonRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity current = load(req.id());
        boolean override = validator.gateHandler(current, DemandStatusEnum.PENDING, actor.userId(),
                manager());
        int rows = mainMapper.update(null, Wrappers.<DemandMainEntity>lambdaUpdate()
                .set(DemandMainEntity::getStatus, DemandStatusEnum.PROCESSING.code()).set(DemandMainEntity::getAcceptedAt, OaTime.now())
                .eq(DemandMainEntity::getId, current.getId())
                .eq(DemandMainEntity::getStatus, DemandStatusEnum.PENDING.code()));
        validator.requireUpdated(rows, mainMapper, current.getId(), DemandStatusEnum.PENDING);
        return notified(current, DemandLogActionEnum.ACCEPT, DemandStatusEnum.PENDING.code(),
                DemandStatusEnum.PROCESSING.code(), actor, override, null, notifier::accepted);
    }

    @Transactional
    public DemandView reject(DemandReasonRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity current = load(req.id());
        boolean override = validator.gateHandler(current, DemandStatusEnum.PENDING, actor.userId(),
                manager());
        String reason = validator.reason(req.reason());
        int rows = mainMapper.update(null, Wrappers.<DemandMainEntity>lambdaUpdate()
                .set(DemandMainEntity::getStatus, DemandStatusEnum.REJECTED.code()).set(DemandMainEntity::getCloseReason, reason)
                .eq(DemandMainEntity::getId, current.getId())
                .eq(DemandMainEntity::getStatus, DemandStatusEnum.PENDING.code()));
        validator.requireUpdated(rows, mainMapper, current.getId(), DemandStatusEnum.PENDING);
        return notified(current, DemandLogActionEnum.REJECT, DemandStatusEnum.PENDING.code(),
                DemandStatusEnum.REJECTED.code(), actor, override, reason,
                fresh -> notifier.rejected(fresh, reason));
    }

    @Transactional
    public DemandView finish(DemandFinishRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity current = load(req.id());
        boolean override = validator.gateHandler(current, DemandStatusEnum.PROCESSING,
                actor.userId(), manager());
        String handleNote = validator.handleNote(req.handleNote());
        int workload = validator.workload(req.workload());
        int rows = mainMapper.update(null, Wrappers.<DemandMainEntity>lambdaUpdate()
                .set(DemandMainEntity::getStatus, DemandStatusEnum.WAITING_ACCEPT.code()).set(DemandMainEntity::getFinishedAt, OaTime.now())
                .set(DemandMainEntity::getWorkload, workload).set(DemandMainEntity::getHandleNote, handleNote)
                .eq(DemandMainEntity::getId, current.getId())
                .eq(DemandMainEntity::getStatus, DemandStatusEnum.PROCESSING.code()));
        validator.requireUpdated(rows, mainMapper, current.getId(), DemandStatusEnum.PROCESSING);
        return notified(current, DemandLogActionEnum.FINISH, DemandStatusEnum.PROCESSING.code(),
                DemandStatusEnum.WAITING_ACCEPT.code(), actor, override, handleNote,
                notifier::finished);
    }

    @Transactional
    public DemandView returnDemand(DemandReasonRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity current = load(req.id());
        validator.gateSubmitter(current, DemandStatusEnum.WAITING_ACCEPT, actor.userId());
        String reason = validator.reason(req.reason());
        int rows = mainMapper.update(null, Wrappers.<DemandMainEntity>lambdaUpdate()
                .set(DemandMainEntity::getStatus, DemandStatusEnum.PROCESSING.code()).set(DemandMainEntity::getCloseReason, reason)
                .eq(DemandMainEntity::getId, current.getId())
                .eq(DemandMainEntity::getStatus, DemandStatusEnum.WAITING_ACCEPT.code()));
        validator.requireUpdated(rows, mainMapper, current.getId(), DemandStatusEnum.WAITING_ACCEPT);
        return notified(current, DemandLogActionEnum.RETURN,
                DemandStatusEnum.WAITING_ACCEPT.code(), DemandStatusEnum.PROCESSING.code(),
                actor, false, reason, fresh -> notifier.returned(fresh, reason));
    }

    @Transactional
    public DemandView verify(DemandVerifyRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity current = load(req.id());
        validator.gateSubmitter(current, DemandStatusEnum.WAITING_ACCEPT, actor.userId());
        DemandValidator.Rating rating = validator.ratings(req);
        LocalDateTime now = OaTime.now();
        int rows = mainMapper.update(null, Wrappers.<DemandMainEntity>lambdaUpdate()
                .set(DemandMainEntity::getStatus, DemandStatusEnum.DONE.code()).set(DemandMainEntity::getVerifiedAt, now)
                .set(DemandMainEntity::getClosedAt, now).set(DemandMainEntity::getRatingSpeed, rating.speed())
                .set(DemandMainEntity::getRatingProfessional, rating.professional())
                .set(DemandMainEntity::getRatingCommunication, rating.communication())
                .set(DemandMainEntity::getRatingOverall, rating.overall())
                .set(DemandMainEntity::getRatingAvg, rating.avg())
                .set(DemandMainEntity::getAcceptNote, rating.acceptNote())
                .eq(DemandMainEntity::getId, current.getId())
                .eq(DemandMainEntity::getStatus, DemandStatusEnum.WAITING_ACCEPT.code()));
        validator.requireUpdated(rows, mainMapper, current.getId(), DemandStatusEnum.WAITING_ACCEPT);
        return notified(current, DemandLogActionEnum.VERIFY,
                DemandStatusEnum.WAITING_ACCEPT.code(), DemandStatusEnum.DONE.code(), actor,
                false, rating.acceptNote(), notifier::verified);
    }

    @Transactional
    public DemandView comment(DemandCommentRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity current = load(req.id());
        validator.gateParticipant(current, actor.userId());
        String content = validator.comment(req.content());
        commentMapper.insert(factory.comment(current.getId(), actor, content));
        logMapper.insert(factory.log(current.getId(), DemandLogActionEnum.COMMENT, null, null,
                actor, false, content));
        notifier.commented(current, actor);
        return row(current);
    }

    @Transactional
    public DemandView reassign(DemandReassignRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity current = load(req.id());
        validator.requireStatus(current, DemandStatusEnum.PENDING);
        DemandUserRefMapper.PersonRow handler = validator.handler(req.handlerId());
        int rows = mainMapper.update(null, Wrappers.<DemandMainEntity>lambdaUpdate()
                .set(DemandMainEntity::getHandlerUserId, handler.userId()).set(DemandMainEntity::getHandlerName, handler.displayName())
                .eq(DemandMainEntity::getId, current.getId())
                .eq(DemandMainEntity::getStatus, DemandStatusEnum.PENDING.code()));
        validator.requireUpdated(rows, mainMapper, current.getId(), DemandStatusEnum.PENDING);
        return notified(current, DemandLogActionEnum.REASSIGN, null, null, actor, true,
                handler.displayName(), notifier::reassigned);
    }

    @Transactional
    public DemandView forceFinish(DemandReasonRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity current = load(req.id());
        validator.requireStatus(current, DemandStatusEnum.WAITING_ACCEPT);
        String reason = validator.reason(req.reason());
        int rows = mainMapper.update(null, Wrappers.<DemandMainEntity>lambdaUpdate()
                .set(DemandMainEntity::getStatus, DemandStatusEnum.DONE.code()).set(DemandMainEntity::getClosedAt, OaTime.now())
                .set(DemandMainEntity::getCloseReason, reason)
                .eq(DemandMainEntity::getId, current.getId())
                .eq(DemandMainEntity::getStatus, DemandStatusEnum.WAITING_ACCEPT.code()));
        validator.requireUpdated(rows, mainMapper, current.getId(), DemandStatusEnum.WAITING_ACCEPT);
        return notified(current, DemandLogActionEnum.FORCE_FINISH,
                DemandStatusEnum.WAITING_ACCEPT.code(), DemandStatusEnum.DONE.code(), actor,
                true, reason, fresh -> notifier.forced(fresh, DemandFactory.nameOf(actor)));
    }

    @Transactional
    public DemandView proxyCreate(DemandProxyCreateRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        DemandUserRefMapper.PersonRow submitter = validator.submitter(req.submitterId());
        DemandUserRefMapper.PersonRow handler = validator.handler(req.handlerId());
        DemandMainEntity entity = factory.created(submitter.userId(), submitter.displayName(),
                handler, validator.form(req), true);
        insertWithRetry(entity);
        logMapper.insert(factory.log(entity.getId(), DemandLogActionEnum.PROXY_CREATE, null,
                DemandStatusEnum.PENDING.code(), actor, true, null));
        notifier.submitted(entity);
        return row(entity);
    }

    /** 管理点旁路判定 (admin 基线恒真; 切片2 「全部」同口径) */
    private boolean manager() {
        return points.holds(DemandConstants.MANAGE_POINT);
    }

    /** 取行 (空 id / 不存在统一 COMMON-0002) */
    private DemandMainEntity load(String rawId) {
        return CommonErrorCode.NOT_FOUND.require(mainMapper.selectById(factory.id(rawId)));
    }

    /** 写后回显行 (与列表行同形) */
    private static DemandView row(DemandMainEntity entity) {
        return DemandMapping.row(entity, OaTime.now());
    }

    /** 落流水 + 现算受众通知 + 回显最新行 */
    private DemandView notified(DemandMainEntity current, DemandLogActionEnum action, Integer from,
            Integer to, LoginPrincipal actor, boolean override, String note,
            Consumer<DemandMainEntity> audience) {
        logMapper.insert(factory.log(current.getId(), action, from, to, actor, override, note));
        DemandMainEntity fresh = CommonErrorCode.NOT_FOUND.require(mainMapper.selectById(current.getId()));
        audience.accept(fresh);
        return row(fresh);
    }

    /** 单号插入: 撞唯一回滚存档点重取 (PG aborted 事务唯一合法续跑形态), 上限后 DEMAND-1012 */
    private void insertWithRetry(DemandMainEntity entity) {
        TransactionStatus status = TransactionAspectSupport.currentTransactionStatus();
        for (int attempt = 1; ; attempt++) {
            Object savepoint = status.createSavepoint();
            try {
                entity.setCode(factory.nextCode());
                mainMapper.insert(entity);
                status.releaseSavepoint(savepoint);
                return;
            } catch (DuplicateKeyException e) { // 撞号即回滚存档点重取, 超限转 DEMAND-1012
                status.rollbackToSavepoint(savepoint);
                if (attempt >= DemandConstants.CODE_RETRY) throw DemandErrorCode.CODE_EXHAUSTED.of();
            }
        }
    }
}