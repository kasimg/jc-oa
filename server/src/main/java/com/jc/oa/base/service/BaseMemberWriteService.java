package com.jc.oa.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.dto.BaseTaskMemberRequest;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.entity.BaseTaskMemberEntity;
import com.jc.oa.base.factory.BaseTaskFactory;
import com.jc.oa.base.mapper.BaseTaskMapper;
import com.jc.oa.base.mapper.BaseTaskMemberMapper;
import com.jc.oa.base.service.support.BaseAccessValidator;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务成员写服务 (任务负责人侧; 挂点 act:basetask.member)。
 * 同任务一行: 退出 = quit_date 落今天; 重新加入 = 恢复行 (join_date 改新日, quit 清空)。
 */
@Service
@RequiredArgsConstructor
public class BaseMemberWriteService {

    private final BaseTaskMapper taskMapper;
    private final BaseTaskMemberMapper memberMapper;
    private final BaseTaskValidator validator;
    private final BaseAccessValidator access;

    @Transactional
    public void member(BaseTaskMemberRequest req) {
        BaseTaskEntity task = BaseErrorCode.TASK_NOT_FOUND.require(taskMapper.selectById(req.taskId()));
        validator.checkRunning(task);
        access.requireTaskLeader(task);
        switch (req.action()) {
            case 1 -> join(req);
            case 2 -> quit(req);
            default -> throw BaseErrorCode.FILTER_BAD.of();
        }
    }

    private void join(BaseTaskMemberRequest req) {
        validator.checkMemberJoin(req.taskId(), req.empId());
        LocalDate joinDate = OaTime.parseDate(req.joinDate());
        if (joinDate == null) {
            joinDate = OaTime.today();
        }
        BaseTaskMemberEntity existing = memberMapper.selectOne(Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                .eq(BaseTaskMemberEntity::getTaskId, req.taskId())
                .eq(BaseTaskMemberEntity::getEmpId, req.empId()));
        if (existing != null) {
            existing.setJoinDate(joinDate);
            existing.setQuitDate(null);
            memberMapper.updateById(existing);
            return;
        }
        String empName = access.employeeNameOf(req.empId());
        memberMapper.insert(BaseTaskFactory.member(req.taskId(), req.empId(), empName, joinDate));
    }

    private void quit(BaseTaskMemberRequest req) {
        BaseTaskMemberEntity existing = BaseErrorCode.EMP_NOT_MEMBER.require(
                memberMapper.selectOne(Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                        .eq(BaseTaskMemberEntity::getTaskId, req.taskId())
                        .eq(BaseTaskMemberEntity::getEmpId, req.empId())
                        .isNull(BaseTaskMemberEntity::getQuitDate)));
        existing.setQuitDate(OaTime.today());
        memberMapper.updateById(existing);
    }
}
