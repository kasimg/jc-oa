package com.jc.oa.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.dto.BaseTaskSettleRequest;
import com.jc.oa.base.entity.BaseTaskDailyEntity;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.entity.BaseTaskMemberEntity;
import com.jc.oa.base.entity.BaseTaskSettleEntity;
import com.jc.oa.base.entity.BaseTaskSettleRowEntity;
import com.jc.oa.base.factory.BaseTaskFactory;
import com.jc.oa.base.mapper.BaseTaskDailyMapper;
import com.jc.oa.base.mapper.BaseTaskMapper;
import com.jc.oa.base.mapper.BaseTaskMemberMapper;
import com.jc.oa.base.mapper.BaseTaskSettleLogMapper;
import com.jc.oa.base.mapper.BaseTaskSettleMapper;
import com.jc.oa.base.mapper.BaseTaskSettleRowMapper;
import com.jc.oa.base.service.support.BaseAccessValidator;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月度量结写服务 (V233 去金额化; 任务负责人侧; 挂点 act:basetask.member)。
 * 点结 = 当月量定稿: 各人超量值 = Σ max(0, 当日量 − 任务保底量) 落表冻结 (薪酬闸依据,
 * 点结后该月日报禁改); 同月重结 = 覆盖重算 (窗口期纠错), 已有更晚月份结算 = 早期月
 * 跨月锁定不可再动; 终态任务照结 (未结月的账要收口)。行为留痕 = base_task_settle_log
 * append-only 快照 (共识 12, 重结不覆盖), HTTP 面另有 sys_op_log 兜底。
 */
@Service
@RequiredArgsConstructor
public class BaseSettleWriteService {

    private final BaseTaskMapper taskMapper;
    private final BaseTaskMemberMapper memberMapper;
    private final BaseTaskDailyMapper dailyMapper;
    private final BaseTaskSettleMapper settleMapper;
    private final BaseTaskSettleRowMapper rowMapper;
    private final BaseTaskSettleLogMapper settleLogMapper;
    private final BaseTaskValidator validator;
    private final BaseAccessValidator access;
    private final BaseSettleNotifier notifier;

    @Transactional
    public long settle(BaseTaskSettleRequest req) {
        BaseTaskEntity task = BaseErrorCode.TASK_NOT_FOUND.require(
                taskMapper.selectByIdForUpdate(req.taskId()));
        validator.checkLegacyTaskOnly(task);
        access.requireTaskLeader(task);
        String ym = validator.checkSettleYm(req.ym());
        validator.checkSettleNotLocked(req.taskId(), ym);
        List<BaseTaskMemberEntity> members = membersInMonth(req.taskId(), YearMonth.parse(ym));
        validator.checkSettleHasMembers(members);
        return persist(task, YearMonth.parse(ym), members);
    }

    /** 落表: 量折叠 → 旧结删除 (重结覆盖) → 主行 + 明细行 + 留痕快照 + 成员通知 (V238) */
    private long persist(BaseTaskEntity task, YearMonth month, List<BaseTaskMemberEntity> members) {
        List<BaseTaskSettleRowEntity> rows = foldRows(task, month, members);
        BaseTaskSettleEntity old = settleMapper.selectOne(Wrappers.<BaseTaskSettleEntity>lambdaQuery()
                .eq(BaseTaskSettleEntity::getTaskId, task.getId())
                .eq(BaseTaskSettleEntity::getYm, month.toString()));
        if (old != null) {
            rowMapper.delete(Wrappers.<BaseTaskSettleRowEntity>lambdaQuery()
                    .eq(BaseTaskSettleRowEntity::getSettleId, old.getId()));
            settleMapper.deleteById(old.getId());
        }
        var actor = ActorUtils.require();
        String operatorName = access.displayName();
        BaseTaskSettleEntity settle = BaseTaskFactory.settle(task.getId(), month.toString(),
                actor.userId(), operatorName, OaTime.now());
        settleMapper.insert(settle);
        for (BaseTaskSettleRowEntity row : rows) {
            row.setSettleId(settle.getId());
            rowMapper.insert(row);
        }
        settleLogMapper.insert(BaseTaskFactory.settleLog(task.getId(), month.toString(),
                rows, operatorName));
        notifier.settleNotified(task, month, rows);
        return settle.getId();
    }

    /** 当月量折叠 (日报一次喂入, 纯内存): 每在册成员一行, Σ max(0, 当日量 − 保底量) */
    private List<BaseTaskSettleRowEntity> foldRows(BaseTaskEntity task, YearMonth month,
            List<BaseTaskMemberEntity> members) {
        List<BaseTaskDailyEntity> dailies = dailyMapper.selectList(
                Wrappers.<BaseTaskDailyEntity>lambdaQuery()
                        .eq(BaseTaskDailyEntity::getTaskId, task.getId())
                        .ge(BaseTaskDailyEntity::getReportDate, month.atDay(1))
                        .le(BaseTaskDailyEntity::getReportDate, month.atEndOfMonth()));
        BigDecimal floor = OaTexts.nvl(task.getFloorQty());
        Map<Long, BigDecimal> overByEmp = new LinkedHashMap<>();
        for (BaseTaskMemberEntity member : members) {
            overByEmp.put(member.getEmpId(), BigDecimal.ZERO);
        }
        for (BaseTaskDailyEntity daily : dailies) {
            if (!overByEmp.containsKey(daily.getEmpId())) {
                continue;
            }
            BigDecimal qty = OaTexts.nvl(daily.getQty());
            BigDecimal over = qty.subtract(floor);
            if (over.signum() > 0) {
                overByEmp.put(daily.getEmpId(), overByEmp.get(daily.getEmpId()).add(over));
            }
        }
        List<BaseTaskSettleRowEntity> rows = new ArrayList<>();
        for (BaseTaskMemberEntity member : members) {
            rows.add(BaseTaskFactory.settleRow(0L, member.getEmpId(), member.getEmpName(),
                    overByEmp.get(member.getEmpId())));
        }
        return rows;
    }

    /** 当月在册成员 (join ≤ 月末 ∧ quit 空或 ≥ 月初; 区间交叠即当月成员) */
    private List<BaseTaskMemberEntity> membersInMonth(long taskId, YearMonth month) {
        return memberMapper.selectList(Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                .eq(BaseTaskMemberEntity::getTaskId, taskId)
                .le(BaseTaskMemberEntity::getJoinDate, month.atEndOfMonth())
                .and(w -> w.isNull(BaseTaskMemberEntity::getQuitDate)
                        .or().ge(BaseTaskMemberEntity::getQuitDate, month.atDay(1))));
    }
}
