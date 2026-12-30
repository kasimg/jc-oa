package com.jc.oa.base.service;

import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.dto.BaseTaskCloseRequest;
import com.jc.oa.base.dto.BaseTaskFloorQtyRequest;
import com.jc.oa.base.dto.BaseTaskLeaderRequest;
import com.jc.oa.base.dto.BaseTaskSaveRequest;
import com.jc.oa.base.entity.BaseInfoEntity;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.factory.BaseTaskFactory;
import com.jc.oa.base.mapper.BaseEmployeeRefMapper;
import com.jc.oa.base.mapper.BaseInfoMapper;
import com.jc.oa.base.mapper.BaseTaskMapper;
import com.jc.oa.base.mapper.BaseProjectRefMapper;
import com.jc.oa.base.mapper.BaseProjectRefMapper.ProjectRow;
import com.jc.oa.base.service.support.BaseAccessValidator;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.DupKeyGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地任务写服务 (项目侧: 建/编/完成/终止/换负责人; 挂点 act:basetask.manage)。
 * V233 一任务一条计价配置: 新建带组合; V238 定案 20: 下发带预估量、保底量转负责人后设
 * (floorQty 端点挂 act:basetask.member)。编辑只改标题/备注/预估量。
 * 行为留痕: 本类端点走 sys_op_log 全站写面兜底 (OpLogAspect, 共识 12), 域级 log 不另建。
 */
@Service
@RequiredArgsConstructor
public class BaseTaskWriteService {

    private final BaseTaskMapper taskMapper;
    private final BaseInfoMapper baseMapper;
    private final BaseProjectRefMapper projectRefMapper;
    private final BaseEmployeeRefMapper employeeRefMapper;
    private final BaseTaskValidator validator;
    private final BaseAccessValidator access;

    /** 新建 (id 空): 组合 + 预估量一体落 (V238 定案 20①: 保底量不随下发, 列默认 0);
     *  编辑: 只改标题/备注/预估量 (estQty 空 = 不改) */
    @Transactional
    public long save(BaseTaskSaveRequest req) {
        if (req.id() == null) {
            return create(req);
        }
        BaseTaskEntity current = requireTask(req.id());
        access.requireProjectOwner(current.getProjectId());
        validator.checkRunning(current);
        String title = BaseTaskFactory.taskTitle(req.title(),
                projectNameOf(current.getProjectId()), baseNameOf(current.getBaseId()));
        current.setTitle(title);
        current.setRemark(OaTexts.blankToNull(OaTexts.trim(req.remark())));
        if (req.estQty() != null) {
            current.setEstQty(req.estQty());
        }
        taskMapper.updateById(current);
        return current.getId();
    }

    /** 保底量后设 (V238 定案 20②: 任务负责人闸 act:basetask.member, 点结当月锁;
     *  0 = 无保底全量计件, 必填显式设值) */
    @Transactional
    public void floorQty(BaseTaskFloorQtyRequest req) {
        BaseTaskEntity current = requireTask(req.taskId());
        validator.checkLegacyTaskOnly(current);
        access.requireTaskLeader(current);
        validator.checkFloorEditable(current);
        validator.checkFloorQty(req.floorQty());
        current.setFloorQty(req.floorQty());
        taskMapper.updateById(current);
    }

    /** 完成 (2) / 终止 (3): 终态停填日报, 已产生的量与量结照算 */
    @Transactional
    public void close(BaseTaskCloseRequest req) {
        BaseTaskEntity current = requireTask(req.id());
        access.requireProjectOwner(current.getProjectId());
        validator.checkRunning(current);
        validator.checkCloseStatus(req.status());
        current.setStatus(req.status());
        taskMapper.updateById(current);
    }

    /** 换负责人 (任务负责人侧管基地业务, 不能碰项目 —— 项目侧保留换人权) */
    @Transactional
    public void leader(BaseTaskLeaderRequest req) {
        BaseTaskEntity current = requireTask(req.id());
        access.requireProjectOwner(current.getProjectId());
        validator.checkRunning(current);
        validator.checkLeader(req.leaderEmpId());
        current.setLeaderEmpId(req.leaderEmpId());
        current.setLeaderName(employeeNameOf(req.leaderEmpId()));
        taskMapper.updateById(current);
    }

    private long create(BaseTaskSaveRequest req) {
        long projectId = access.projectIdOf(req.projectCode());
        access.requireProjectOwner(projectId);
        ProjectRow project = BaseErrorCode.PROJECT_NOT_FOUND
                .require(projectRefMapper.findProject(projectId));
        BaseInfoEntity base = BaseErrorCode.BASE_NOT_FOUND.require(baseMapper.selectById(req.baseId()));
        validator.checkCreate(projectId, req.baseId(), req.dataType(), req.unit(), req.stage());
        BaseTaskEntity entity = BaseTaskFactory.task(projectId, req.baseId(), req,
                project.name(), base.getName());
        // 撞号并发窗 (预检查重与落库之间): uk 折业务码 BASE-1008, 其余原样冒 SYS-500
        DupKeyGuard.guard(() -> taskMapper.insert(entity), BaseErrorCode.DUP_UKS);
        if (req.leaderEmpId() != null) {
            validator.checkLeader(req.leaderEmpId());
            entity.setLeaderEmpId(req.leaderEmpId());
            entity.setLeaderName(employeeNameOf(req.leaderEmpId()));
            taskMapper.updateById(entity);
        }
        return entity.getId();
    }

    private BaseTaskEntity requireTask(long id) {
        return BaseErrorCode.TASK_NOT_FOUND.require(taskMapper.selectById(id));
    }

    private String projectNameOf(long projectId) {
        ProjectRow project = projectRefMapper.findProject(projectId);
        return OaTexts.text(project == null ? null : project.name());
    }

    /** 基地展示名 = base_info.name (V221 起自有列; 未挂部门基地照常下发, 不扫组织节点) */
    private String baseNameOf(long baseId) {
        BaseInfoEntity base = baseMapper.selectById(baseId);
        return OaTexts.text(base == null ? null : base.getName());
    }

    private String employeeNameOf(long empId) {
        return OaTexts.text(employeeRefMapper.activeEmployees().stream()
                .filter(row -> row.employeeId() == empId)
                .map(BaseEmployeeRefMapper.EmployeeRow::empName)
                .findFirst().orElse(null));
    }
}
