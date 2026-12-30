package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.settle.SettleBizReturnConstants;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.factory.SettleFactory;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleApplyStepMapper;
import com.jc.oa.settle.service.SettleBizReturnGuard.Evaluation;
import com.jc.oa.settle.service.SettleBizReturnSupport.Group;
import com.jc.oa.settle.service.SettleBizReturnValidator.Input;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 商务退回单执行单元写体 (每单元独立事务): 锁批 → 复判 → 整批回已回退 + 留痕 + 双侧通知。 */
@Service
@RequiredArgsConstructor
public class SettleBizReturnWriteService {

    private final SettleApplyMapper applyMapper;
    private final SettleApplyStepMapper stepMapper;
    private final SettleFactory factory;
    private final SettleBizReturnGuard guard;
    private final SettleBizReturnSupport support;
    private final SettleApplyNotifier notifier;
    private final SettleTrailWriter trailWriter;
    private final SettlePricingHistoryHook pricingHistoryHook;

    /** 单元执行结果 */
    public record Outcome(Group group, List<SettleApplyEntity> rows, boolean success,
            String blockCode, String blockMessage, Integer newVersion) {
    }

    /** 加锁后复判并整批退回; 阻断时整批跳过 (无任何写入) */
    @Transactional
    public Outcome executeUnit(Group group, Input input) {
        List<SettleApplyEntity> rows = support.lockUnit(group);
        if (rows.isEmpty()) {
            return skipped(group, group.rows(), SettleBizReturnConstants.BLOCK_NOT_FOUND,
                    SettleBizReturnConstants.MSG_NOT_FOUND);
        }
        Evaluation eval = guard.evaluate(rows, group.batchCode(), input);
        if (!eval.reversible()) {
            return skipped(group, rows, eval.block().code(), eval.block().message());
        }
        return applyReturn(rows, group, eval);
    }

    private Outcome applyReturn(List<SettleApplyEntity> rows, Group group, Evaluation eval) {
        int oldStatus = rows.get(0).getStatus();
        int newVersion = (rows.get(0).getVersion() == null ? 1 : rows.get(0).getVersion()) + 1;
        boolean communicate = eval.needCommunication();
        String node = oldStatus == SettleConstants.APPLY_STATUS_BIZ
                ? SettleConstants.NODE_BIZ : SettleConstants.NODE_BIZ_RETURN;
        String operator = SettleSession.currentName();
        for (SettleApplyEntity row : rows) {
            String reason = eval.reasons().get(row.getId());
            String trailNote = communicate
                    ? reason + SettleBizReturnConstants.COMMUNICATED_NOTE_SUFFIX : reason;
            stepMapper.insert(factory.step(row.getId(), newVersion, node, 3, operator, trailNote));
            markReturned(row.getId(), newVersion, reason);
            pricingHistoryHook.recordApplyStatus(row, SettleConstants.APPLY_STATUS_RETURNED,
                    "REJECT", trailNote, newVersion);
            trailWriter.applyStatus(row, newVersion, row.getStatus(),
                    SettleConstants.APPLY_STATUS_RETURNED, "REJECT", trailNote, OaTime.today());
        }
        String repReason = eval.reasons().get(rows.get(0).getId());
        notifier.rejectedBatch(rows, node, repReason);
        if (communicate) {
            notifier.bizReturnedToSuppliers(rows, eval.reasons());
        }
        return new Outcome(group, rows, true, null, null, newVersion);
    }

    private void markReturned(long id, int version, String reason) {
        applyMapper.update(null, new LambdaUpdateWrapper<SettleApplyEntity>()
                .eq(SettleApplyEntity::getId, id)
                .set(SettleApplyEntity::getStatus, SettleConstants.APPLY_STATUS_RETURNED)
                .set(SettleApplyEntity::getVersion, version)
                .set(SettleApplyEntity::getRemark, reason)
                .set(SettleApplyEntity::getRejectNote, reason)
                .set(SettleApplyEntity::getUpdatedAt, OaTime.now()));
    }

    private static Outcome skipped(Group group, List<SettleApplyEntity> rows, String code,
            String message) {
        return new Outcome(group, rows, false, code, message, null);
    }
}
