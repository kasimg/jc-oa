package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.DepartmentLeaderRequest;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.mapper.OrgDepartmentMapper;
import com.jc.oa.hros.org.mapper.OrgEmployeeRefMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门负责人/分管领导写口 (§7.1 seq=66~68/312~313): {id, emp_id}, emp_id 空 = 卸任。
 * 姓名快照由员工档案回读, 不信前端文本; 每次变更写一条留痕, 供删除预校验「兼任」先卸任。
 */
@Service
@RequiredArgsConstructor
public class OrgDepartmentLeaderWriteService {

    private final OrgDepartmentMapper departmentMapper;
    private final OrgDepartmentQueryService queryService;
    private final OrgEmployeeRefMapper employeeRefMapper;
    private final OrgChangeHistoryWriteService historyWriteService;

    @Transactional
    public void updateLeader(DepartmentLeaderRequest req) {
        update(req, false);
    }

    @Transactional
    public void updateBranchLeader(DepartmentLeaderRequest req) {
        update(req, true);
    }

    /** 两条写口共用编排: branch=true 写分管领导列, 否则写负责人列 */
    private void update(DepartmentLeaderRequest req, boolean branch) {
        OrgDepartmentEntity department = OrgErrorCode.DEPARTMENT_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(req.id())));
        if (Integer.valueOf(OrgDepartmentStatusEnum.CLOSED.code()).equals(department.getStatus())) {
            throw OrgErrorCode.DEPARTMENT_ALREADY_CLOSED.of();
        }
        OrgEmployeeRefMapper.EmployeeRow employee = resolveEmployee(req.empId());
        Long newEmpId = employee == null ? null : employee.employeeId();
        String newName = employee == null ? null : OaTexts.blankToNull(OaTexts.trim(employee.empName()));
        Long oldEmpId = branch ? department.getBranchLeaderEmpId() : department.getLeaderEmpId();
        String oldName = branch ? department.getBranchLeaderName() : department.getLeaderName();
        if (Objects.equals(oldEmpId, newEmpId) && Objects.equals(oldName, newName)) {
            return;
        }
        var update = Wrappers.<OrgDepartmentEntity>lambdaUpdate()
                .eq(OrgDepartmentEntity::getId, department.getId());
        if (branch) {
            update.set(OrgDepartmentEntity::getBranchLeaderEmpId, newEmpId)
                    .set(OrgDepartmentEntity::getBranchLeaderName, newName);
        } else {
            update.set(OrgDepartmentEntity::getLeaderEmpId, newEmpId)
                    .set(OrgDepartmentEntity::getLeaderName, newName);
        }
        departmentMapper.update(null, update);
        String template = branch ? OrgConstants.HISTORY_BRANCH_LEADER : OrgConstants.HISTORY_LEADER;
        historyWriteService.record(department.getId(), String.format(template,
                ActorUtils.nicknameOrSystem(), display(oldName), display(newName)));
    }

    /** emp_id 空 = 卸任; 传了值则须命中未删员工 (ORG-1056) */
    private OrgEmployeeRefMapper.EmployeeRow resolveEmployee(String rawEmpId) {
        if (!OaTexts.hasText(rawEmpId)) {
            return null;
        }
        Long empId = OrgIdUtils.parseOrNull(rawEmpId);
        OrgEmployeeRefMapper.EmployeeRow employee = empId == null ? null : employeeRefMapper.findById(empId);
        if (employee == null) {
            throw OrgErrorCode.EMPLOYEE_NOT_FOUND.of();
        }
        return employee;
    }

    /** 留痕里空姓名用统一短横占位, 避免出现「由「」变更为「」」 */
    private static String display(String name) {
        return OaTexts.hasText(name) ? name : OaConstants.DASH;
    }
}
