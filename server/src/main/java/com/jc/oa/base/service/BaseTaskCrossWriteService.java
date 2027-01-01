package com.jc.oa.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.entity.BaseTaskDailyEntity;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.entity.BaseTaskMemberEntity;
import com.jc.oa.base.factory.BaseTaskFactory;
import com.jc.oa.base.mapper.BaseTaskDailyLogMapper;
import com.jc.oa.base.mapper.BaseTaskDailyMapper;
import com.jc.oa.base.mapper.BaseTaskMapper;
import com.jc.oa.base.mapper.BaseTaskMemberMapper;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.project.service.ProjectCrossWriteService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地域跨域写窄窗口 (总纲 19d): 仅向 baseoperating 域开放 OPERATING 任务的建/改/关/成员/代录日报与行锁。
 * 绝不对外暴露 base_task 实体或 mapper；所有并发窗口均先锁 base_task 行 (SELECT ... FOR UPDATE)。
 */
@Service
@RequiredArgsConstructor
public class BaseTaskCrossWriteService {

    /** 锁定后的任务只读投影 (不出实体类, 守总纲 19b) */
    public record LockedTaskSnapshot(long id, long projectId, long baseId, int status,
            Long leaderEmpId, boolean calcPerf, String title) {
    }

    private final BaseTaskMapper taskMapper;
    private final BaseTaskMemberMapper memberMapper;
    private final BaseTaskDailyMapper dailyMapper;
    private final BaseTaskDailyLogMapper dailyLogMapper;
    private final BaseTaskValidator validator;
    private final ProjectCrossWriteService projectWindow;

    /** 获取 OPERATING 任务悲观行锁 (同事务内串行化日报、量结、解锁与重结) */
    @Transactional
    public LockedTaskSnapshot lockOperatingTask(long taskId) {
        BaseTaskEntity task = requireOperatingTaskForUpdate(taskId);
        return toSnapshot(task);
    }

    /** 创建基地经营任务 (允许同项目×基地×执行计价明细多任务并存) */
    @Transactional
    public long createOperatingTask(long projectId, long baseId, long pricingDetailId,
            String title, String dataType, String unit, String stage, BigDecimal estQty,
            Long leaderEmpId, String leaderName, boolean calcPerf, String remark,
            String projectName, String baseName) {
        BaseTaskEntity entity = BaseTaskFactory.operatingTask(projectId, baseId, pricingDetailId,
                title, dataType, unit, stage, estQty, leaderEmpId, leaderName, calcPerf, remark,
                projectName, baseName);
        taskMapper.insert(entity);
        return entity.getId();
    }

    /** 创建基地门户去班组化任务（ADR 0031 / V490：设置 ownerUserId / ownerName / perfRuleId） */
    @Transactional
    public long createPortalTask(long projectId, long baseId, long pricingDetailId, String title,
            Long ownerUserId, String ownerName, Long perfRuleId, String remark) {
        BaseTaskEntity entity = new BaseTaskEntity();
        entity.setBaseId(baseId);
        entity.setProjectId(projectId);
        entity.setPricingDetailId(pricingDetailId);
        entity.setTaskType("OPERATING");
        entity.setTitle(title);
        entity.setOwnerUserId(ownerUserId);
        entity.setOwnerName(OaTexts.text(ownerName));
        entity.setLeaderEmpId(ownerUserId);
        entity.setLeaderName(OaTexts.text(ownerName));
        entity.setPerfRuleId(perfRuleId);
        entity.setCalcPerf(Boolean.TRUE);
        entity.setStatus(1);
        entity.setRemark(OaTexts.blankToNull(OaTexts.trim(remark)));
        taskMapper.insert(entity);
        return entity.getId();
    }

    /** 更新基地经营任务 (仅改标题/预估量/是否计算绩效/备注) */
    @Transactional
    public void updateOperatingTask(long taskId, String title, BigDecimal estQty,
            boolean calcPerf, String remark, String projectName, String baseName) {
        BaseTaskEntity task = requireOperatingTaskForUpdate(taskId);
        validator.checkRunning(task);
        task.setTitle(BaseTaskFactory.taskTitle(title, projectName, baseName));
        task.setEstQty(estQty);
        task.setCalcPerf(calcPerf);
        task.setRemark(OaTexts.blankToNull(OaTexts.trim(remark)));
        taskMapper.updateById(task);
    }

    /** 完成/终止基地经营任务 */
    @Transactional
    public void closeOperatingTask(long taskId, int status) {
        BaseTaskEntity task = requireOperatingTaskForUpdate(taskId);
        validator.checkRunning(task);
        validator.checkCloseStatus(status);
        task.setStatus(status);
        taskMapper.updateById(task);
    }

    /** 更换基地经营任务负责人 */
    @Transactional
    public void reassignOperatingLeader(long taskId, long leaderEmpId, String leaderName) {
        BaseTaskEntity task = requireOperatingTaskForUpdate(taskId);
        validator.checkRunning(task);
        task.setLeaderEmpId(leaderEmpId);
        task.setLeaderName(OaTexts.text(leaderName));
        taskMapper.updateById(task);
    }

    /** 添加成员 (退出后再加入自动恢复行，历史日报保留) */
    @Transactional
    public void addMember(long taskId, long empId, String empName, LocalDate joinDate) {
        BaseTaskEntity task = requireOperatingTaskForUpdate(taskId);
        validator.checkRunning(task);
        validator.checkOperatingMemberNotIn(taskId, empId);
        LocalDate effectiveJoin = joinDate == null ? OaTime.today() : joinDate;
        BaseTaskMemberEntity existing = memberMapper.selectOne(Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                .eq(BaseTaskMemberEntity::getTaskId, taskId)
                .eq(BaseTaskMemberEntity::getEmpId, empId));
        if (existing != null) {
            existing.setEmpName(OaTexts.text(empName));
            existing.setJoinDate(effectiveJoin);
            existing.setQuitDate(null);
            memberMapper.updateById(existing);
            return;
        }
        memberMapper.insert(BaseTaskFactory.member(taskId, empId, OaTexts.text(empName), effectiveJoin));
    }

    /** 移除成员 (设退出日为今天，保留历史日报) */
    @Transactional
    public void removeMember(long taskId, long empId) {
        BaseTaskEntity task = requireOperatingTaskForUpdate(taskId);
        validator.checkRunning(task);
        BaseTaskMemberEntity existing = BaseErrorCode.EMP_NOT_MEMBER.require(
                memberMapper.selectOne(Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                        .eq(BaseTaskMemberEntity::getTaskId, taskId)
                        .eq(BaseTaskMemberEntity::getEmpId, empId)
                        .isNull(BaseTaskMemberEntity::getQuitDate)));
        existing.setQuitDate(OaTime.today());
        memberMapper.updateById(existing);
    }

    /** 量结前组长/基地负责人代录或修正日报 (带悲观行锁与值变留痕) */
    @Transactional
    public long proxyEditDaily(long taskId, long empId, String fallbackEmpName,
            LocalDate reportDate, BigDecimal qty, Long selfEmpId, String operatorName) {
        BaseTaskEntity task = requireOperatingTaskForUpdate(taskId);
        validator.checkRunning(task);
        BaseTaskMemberEntity member = memberMapper.selectOne(Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                .eq(BaseTaskMemberEntity::getTaskId, taskId)
                .eq(BaseTaskMemberEntity::getEmpId, empId));
        BaseTaskDailyEntity old = validator.findDaily(taskId, empId, reportDate);
        validator.checkOperatingProxyDaily(task, member, old, reportDate, qty);
        projectWindow.recordBaseTaskDailyQty(task.getProjectId(), qty);
        BigDecimal oldQty = old == null ? null : old.getQty();
        if (old != null) {
            dailyMapper.deleteById(old.getId());
        }
        String empName = member != null ? OaTexts.text(member.getEmpName()) : OaTexts.text(fallbackEmpName);
        BaseTaskDailyEntity entity = BaseTaskFactory.daily(taskId, empId, empName, reportDate, qty);
        dailyMapper.insert(entity);
        if (oldQty == null || oldQty.compareTo(qty) != 0) {
            boolean selfFlag = Objects.equals(selfEmpId, empId);
            dailyLogMapper.insert(BaseTaskFactory.dailyLog(taskId, empId, empName, reportDate,
                    oldQty, qty, selfFlag, OaTexts.text(operatorName)));
        }
        return entity.getId();
    }

    private BaseTaskEntity requireOperatingTaskForUpdate(long taskId) {
        BaseTaskEntity task = BaseErrorCode.TASK_NOT_FOUND.require(taskMapper.selectByIdForUpdate(taskId));
        validator.checkOperatingType(task);
        return task;
    }

    private static LockedTaskSnapshot toSnapshot(BaseTaskEntity task) {
        return new LockedTaskSnapshot(
                task.getId(),
                task.getProjectId(),
                task.getBaseId(),
                task.getStatus() == null ? 1 : task.getStatus(),
                task.getLeaderEmpId(),
                !Boolean.FALSE.equals(task.getCalcPerf()),
                OaTexts.text(task.getTitle()));
    }
}
