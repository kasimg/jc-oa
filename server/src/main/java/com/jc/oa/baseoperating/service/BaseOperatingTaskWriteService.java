package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.service.BaseTaskCrossWriteService;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOpTaskCloseRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskDailyRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskLeaderRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskMemberRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskSaveRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskSettleRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskUnlockRequest;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleEntity;
import com.jc.oa.baseoperating.factory.BaseOperatingTaskFactory;
import com.jc.oa.baseoperating.mapper.BaseOpTaskSettleDailyMapper;
import com.jc.oa.baseoperating.mapper.BaseOpTaskSettleMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.EmpRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.PricingDetailRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskDailyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskMemberRow;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营任务写服务:
 * 1) 建/改/关/换负责人（允许同项目×基地×执行计价明细建多条任务）;
 * 2) 成员加/退（允许 HQ 或他基地临时支援；退出保留历史日报）;
 * 3) 量结前组长代录/修正日报（走 BaseTaskCrossWriteService 悲观行锁 + 值变留痕）;
 * 4) 按月独立量结与随时解锁重结（追加新版本并保留历次逐人逐日原始产量快照；并发由 base_task 行锁串行化）。
 */
@Service
@RequiredArgsConstructor
public class BaseOperatingTaskWriteService {

    /** 成员操作回执 (含是否外部临时支援与提示文案) */
    public record MemberSaveView(long taskId, long empId, boolean externalSupport, String supportWarning) {
    }

    /** 量结/解锁回执 */
    public record SettleActionView(long settleId, long taskId, String ym, int versionNo, String status) {
    }

    private final BaseOperatingTaskValidator validator;
    private final BaseOperatingTaskAccessValidator accessValidator;
    private final BaseAccessScopeService accessScope;
    private final BaseTaskCrossWriteService baseTaskCrossWrite;
    private final BaseOperatingTaskRefMapper taskRefMapper;
    private final BaseOpTaskSettleMapper settleMapper;
    private final BaseOpTaskSettleDailyMapper settleDailyMapper;
    private final BaseOperatingTaskSettleNotifier settleNotifier;

    /** 新建或更新基地经营任务 */
    @Transactional
    public long save(BaseOpTaskSaveRequest req) {
        if (req.id() == null) {
            return create(req);
        }
        OperatingTaskRow task = validator.requireOperatingTask(req.id());
        accessValidator.requireCanManageTask(task);
        ProjectRow project = validator.requireProjectById(task.projectId());
        BaseRow base = validator.requireOperatingBase(task.baseId());
        boolean calcPerf = req.calcPerf() == null ? task.calcPerf() : req.calcPerf();
        baseTaskCrossWrite.updateOperatingTask(
                task.id(), req.title(), req.estQty(), calcPerf, req.remark(),
                project.name(), base.name());
        return task.id();
    }

    /** 完成或终止任务 */
    @Transactional
    public void close(BaseOpTaskCloseRequest req) {
        OperatingTaskRow task = validator.requireOperatingTask(req.taskId());
        accessValidator.requireCanManageTask(task);
        validator.checkCloseStatus(req.status());
        baseTaskCrossWrite.closeOperatingTask(task.id(), req.status());
    }

    /** 更换任务负责人 */
    @Transactional
    public void leader(BaseOpTaskLeaderRequest req) {
        OperatingTaskRow task = validator.requireOperatingTask(req.taskId());
        accessValidator.requireCanManageTask(task);
        EmpRow leader = validator.requireOnDutyEmployee(req.leaderEmpId(), true);
        baseTaskCrossWrite.reassignOperatingLeader(task.id(), leader.employeeId(), leader.empName());
    }

    /** 成员加入或退出（允许添加总部或他基地员工临时支援并返回提示） */
    @Transactional
    public MemberSaveView member(BaseOpTaskMemberRequest req) {
        OperatingTaskRow task = validator.requireOperatingTask(req.taskId());
        accessValidator.requireCanOperateTask(task);
        validator.checkMemberAction(req.action());
        if (req.action() == 2) {
            baseTaskCrossWrite.removeMember(task.id(), req.empId());
            return new MemberSaveView(task.id(), req.empId(), false, "");
        }
        EmpRow emp = validator.requireOnDutyEmployee(req.empId(), false);
        LocalDate joinDate = OaTime.parseDate(OaTexts.trim(req.joinDate()));
        baseTaskCrossWrite.addMember(task.id(), emp.employeeId(), emp.empName(), joinDate);
        Long ownBaseId = accessScope.resolveOwnBaseIdByDept(emp.departmentId());
        boolean external = !Objects.equals(ownBaseId, task.baseId());
        return new MemberSaveView(task.id(), emp.employeeId(), external,
                external ? BaseOperatingConstants.EXTERNAL_SUPPORT_WARNING : "");
    }

    /** 量结前组长/基地负责人代录或修正日报（与 App 日报共用同一 base_task 悲观行锁） */
    @Transactional
    public long proxyDaily(BaseOpTaskDailyRequest req) {
        OperatingTaskRow task = validator.requireOperatingTask(req.taskId());
        accessValidator.requireCanOperateTask(task);
        LocalDate reportDate = validator.parseDailyDateOrToday(req.reportDate());
        validator.checkDailyQty(req.qty());
        EmpRow emp = validator.requireOnDutyEmployee(req.empId(), false);
        return baseTaskCrossWrite.proxyEditDaily(
                task.id(), emp.employeeId(), emp.empName(), reportDate, req.qty(),
                accessValidator.currentEmpIdOrNull(), accessValidator.currentDisplayName());
    }

    /**
     * 按月独立量结（并发经 base_task FOR UPDATE 行锁串行化）：
     * 后月已结不阻断前月重结，每次量结追加新版本并全量固化当月逐人逐日原始产量快照。
     */
    @Transactional
    public SettleActionView settle(BaseOpTaskSettleRequest req) {
        OperatingTaskRow task = validator.requireOperatingTask(req.taskId());
        accessValidator.requireCanOperateTask(task);
        YearMonth ym = validator.parseSettleYm(req.ym());

        baseTaskCrossWrite.lockOperatingTask(task.id());
        String ymStr = ym.toString();
        validator.checkNotAlreadySettled(findActiveSettle(task.id(), ymStr));

        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();
        List<TaskMemberRow> membersInMonth = taskRefMapper.taskMembers(task.id()).stream()
                .filter(m -> (m.joinDate() == null || !m.joinDate().isAfter(to))
                        && (m.quitDate() == null || !m.quitDate().isBefore(from)))
                .toList();
        List<TaskDailyRow> dailies = taskRefMapper.taskDailies(task.id(), from, to);
        validator.checkSettleNotEmpty(membersInMonth, dailies);
        SettleActionView result = persistSettleVersion(task.id(), ymStr, dailies);
        settleNotifier.notifySettled(task, ymStr, result.versionNo(), membersInMonth, dailies);
        return result;
    }

    /**
     * 解锁指定月份量结（后月已结不限制解锁前月；保留原版本与快照，状态转 UNLOCKED）。
     */
    @Transactional
    public SettleActionView unlock(BaseOpTaskUnlockRequest req) {
        OperatingTaskRow task = validator.requireOperatingTask(req.taskId());
        accessValidator.requireCanOperateTask(task);
        YearMonth ym = validator.parseYmOrCurrent(req.ym());

        baseTaskCrossWrite.lockOperatingTask(task.id());
        String ymStr = ym.toString();
        BaseOpTaskSettleEntity active = validator.requireActiveSettle(findActiveSettle(task.id(), ymStr));

        var actor = ActorUtils.require();
        active.setStatus(BaseOperatingConstants.SETTLE_STATUS_UNLOCKED);
        active.setUnlockedBy(actor.userId());
        active.setUnlockedName(accessValidator.currentDisplayName());
        active.setUnlockedAt(OaTime.now());
        active.setUnlockReason(OaTexts.blankToNull(OaTexts.trim(req.reason())));
        settleMapper.updateById(active);

        return new SettleActionView(
                active.getId(), task.id(), ymStr,
                active.getVersionNo() == null ? 1 : active.getVersionNo(),
                BaseOperatingConstants.SETTLE_STATUS_UNLOCKED);
    }

    private SettleActionView persistSettleVersion(long taskId, String ymStr, List<TaskDailyRow> dailies) {
        int nextVersion = nextVersionNo(taskId, ymStr);
        BigDecimal totalQty = dailies.stream()
                .map(d -> OaTexts.nvl(d.qty()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        var actor = ActorUtils.require();
        BaseOpTaskSettleEntity settle = BaseOperatingTaskFactory.settleVersion(
                taskId, ymStr, nextVersion, totalQty, actor.userId(),
                accessValidator.currentDisplayName(), OaTime.now());
        settleMapper.insert(settle);
        for (TaskDailyRow d : dailies) {
            settleDailyMapper.insert(BaseOperatingTaskFactory.settleDailySnapshot(
                    settle.getId(), taskId, ymStr,
                    d.empId(), d.empName(), d.reportDate(), d.qty()));
        }
        return new SettleActionView(
                settle.getId(), taskId, ymStr, nextVersion, BaseOperatingConstants.SETTLE_STATUS_ACTIVE);
    }

    private BaseOpTaskSettleEntity findActiveSettle(long taskId, String ymStr) {
        return settleMapper.selectOne(Wrappers.<BaseOpTaskSettleEntity>lambdaQuery()
                .eq(BaseOpTaskSettleEntity::getTaskId, taskId)
                .eq(BaseOpTaskSettleEntity::getYm, ymStr)
                .eq(BaseOpTaskSettleEntity::getStatus, BaseOperatingConstants.SETTLE_STATUS_ACTIVE));
    }

    private long create(BaseOpTaskSaveRequest req) {
        ProjectRow project = validator.requireProjectByCode(req.projectCode());
        BaseRow base = validator.requireOperatingBase(req.baseId());
        PricingDetailRow detail = validator.validateCreateTask(project, base.id(), req.pricingDetailId());
        Long leaderEmpId = null;
        String leaderName = null;
        if (req.leaderEmpId() != null) {
            EmpRow leader = validator.requireOnDutyEmployee(req.leaderEmpId(), true);
            leaderEmpId = leader.employeeId();
            leaderName = leader.empName();
        }
        boolean calcPerf = req.calcPerf() == null || req.calcPerf();
        return baseTaskCrossWrite.createOperatingTask(
                project.id(), base.id(), detail.id(),
                req.title(), detail.dataType(), detail.unit(), detail.stage(),
                req.estQty(), leaderEmpId, leaderName, calcPerf, req.remark(),
                project.name(), base.name());
    }

    private int nextVersionNo(long taskId, String ym) {
        List<BaseOpTaskSettleEntity> existing = settleMapper.selectList(
                Wrappers.<BaseOpTaskSettleEntity>lambdaQuery()
                        .eq(BaseOpTaskSettleEntity::getTaskId, taskId)
                        .eq(BaseOpTaskSettleEntity::getYm, ym)
                        .orderByDesc(BaseOpTaskSettleEntity::getVersionNo));
        if (existing.isEmpty() || existing.get(0).getVersionNo() == null) {
            return 1;
        }
        return existing.get(0).getVersionNo() + 1;
    }
}
