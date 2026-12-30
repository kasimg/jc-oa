package com.jc.oa.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.dto.BaseTaskDailyRequest;
import com.jc.oa.base.entity.BaseTaskDailyEntity;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.entity.BaseTaskMemberEntity;
import com.jc.oa.base.factory.BaseTaskFactory;
import com.jc.oa.base.mapper.BaseTaskDailyLogMapper;
import com.jc.oa.base.mapper.BaseTaskDailyMapper;
import com.jc.oa.base.mapper.BaseTaskMapper;
import com.jc.oa.base.mapper.BaseTaskMemberMapper;
import com.jc.oa.base.service.support.BaseAccessValidator;
import com.jc.oa.project.service.ProjectCrossWriteService;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务日报写服务 (V233 单量简化: 一任务一单位一行量; 挂点: 无 —— 在册成员自填 +
 * 负责人代改当事人闸, 照 task 域先例进 ArchUnit WRITE_ENDPOINT_ALLOWLIST;
 * 任务进行中才可填, 同天重填覆盖 = 删旧插新, 已点结月禁改由 Validator 闸)。
 * V238: 值变落痕 base_task_daily_log (append-only, 自改/代改标识 + 操作人)。
 */
@Service
@RequiredArgsConstructor
public class BaseDailyWriteService {

    private final BaseTaskMapper taskMapper;
    private final BaseTaskDailyMapper dailyMapper;
    private final BaseTaskDailyLogMapper dailyLogMapper;
    private final BaseTaskMemberMapper memberMapper;
    private final BaseTaskValidator validator;
    private final BaseAccessValidator access;
    private final ProjectCrossWriteService projectWindow;

    @Transactional
    public long daily(BaseTaskDailyRequest req) {
        BaseTaskEntity task = BaseErrorCode.TASK_NOT_FOUND.require(
                taskMapper.selectByIdForUpdate(req.taskId()));
        validator.checkRunning(task);
        Long empId = validator.resolveDailyTarget(req.empId(), access.currentEmpIdOrNull());
        access.requireDailyAuthor(task, empId);
        LocalDate reportDate = OaTime.parseDate(req.reportDate());
        if (reportDate == null) {
            reportDate = OaTime.today();
        }
        validator.checkDaily(task, empId, reportDate, req.qty());
        projectWindow.recordBaseTaskDailyQty(task.getProjectId(), req.qty());
        BaseTaskMemberEntity member = memberMapper.selectOne(Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                .eq(BaseTaskMemberEntity::getTaskId, req.taskId())
                .eq(BaseTaskMemberEntity::getEmpId, empId));
        BaseTaskDailyEntity old = validator.findDaily(req.taskId(), empId, reportDate);
        BigDecimal oldQty = old == null ? null : old.getQty();
        if (old != null) {
            dailyMapper.deleteById(old.getId());
        }
        String empName = OaTexts.text(member == null ? null : member.getEmpName());
        BaseTaskDailyEntity entity = BaseTaskFactory.daily(req.taskId(), empId,
                empName, reportDate, req.qty());
        dailyMapper.insert(entity);
        logChange(req.taskId(), empId, empName, reportDate, oldQty, req.qty());
        return entity.getId();
    }

    /** 量变落痕 (V238 定案 15: 值变即落痕不抵消 —— 首报从无到有、改回原值也是两条记录;
     *  值不变不落痕, 前端 dirty 检查只是省请求, 服务端这道闸才是语义单源) */
    private void logChange(long taskId, long empId, String empName, LocalDate reportDate,
            BigDecimal oldQty, BigDecimal newQty) {
        if (oldQty != null && oldQty.compareTo(newQty) == 0) {
            return;
        }
        Long selfEmpId = access.currentEmpIdOrNull();
        boolean selfFlag = Objects.equals(selfEmpId, empId);
        dailyLogMapper.insert(BaseTaskFactory.dailyLog(taskId, empId, empName, reportDate,
                oldQty, newQty, selfFlag, access.displayName()));
    }
}
