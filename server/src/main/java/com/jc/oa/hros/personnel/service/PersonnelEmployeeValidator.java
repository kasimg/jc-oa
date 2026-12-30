package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import java.time.LocalDate;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 员工写规则闸 (红线 I 节 24: 多行规则判断外置): 状态机位/入职日期/引用存在性/工号唯一。
 * 错误出口全走 PersonnelErrorCode, 闸序与原 service 方法体内判断顺序一致。
 * 部门/岗位等引用存在性走 PersonnelRefMapper exists 投影 (2026-11-07 数据域清欠期②收编)。
 */
@Component
@RequiredArgsConstructor
public class PersonnelEmployeeValidator {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelRefMapper refMapper;
    private final OrgDataScopeService dataScope;

    /** 员工存在性与组织数据范围闸 (不可见同折 PER-1001 防探测)。 */
    public PersonnelEmployeeEntity requireVisible(Long employeeId) {
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeId == null ? null : employeeMapper.selectById(employeeId));
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && !visible.contains(employee.getId())) {
            throw PersonnelErrorCode.EMPLOYEE_NOT_FOUND.of();
        }
        return employee;
    }

    /** 状态机前置闸: 非期望态统一 PER-1008 带当前态文案 */
    public void checkStatusIs(PersonnelEmployeeEntity e, WorkStatusEnum expected) {
        if (WorkStatusEnum.ofCode(e.getWorkStatus()) != expected) {
            throw PersonnelErrorCode.STATUS_NOT_ALLOWED.of(WorkStatusEnum.textOf(e.getWorkStatus()));
        }
    }

    /** 入职日期闸: 晚于当天 = PER-1006 显式拒 (原站此情形静默不生效, 有意偏离) */
    public void checkHireDateNotFuture(LocalDate hireDate) {
        if (hireDate.isAfter(OaTime.today())) {
            throw PersonnelErrorCode.HIRE_DATE_FUTURE.of(hireDate);
        }
    }

    /** 部门引用闸: 未解析出或查无 = PER-1010 —— 写侧引用必须真存在 */
    public void checkDepartmentRef(Long deptId) {
        if (deptId == null || !refMapper.existsDepartment(deptId)) {
            throw PersonnelErrorCode.DEPARTMENT_NOT_FOUND.of();
        }
    }

    /** 岗位引用闸 (同 PER-1011 口径) */
    public void checkPositionRef(Long posId) {
        if (posId == null || !refMapper.existsPosition(posId)) {
            throw PersonnelErrorCode.POSITION_NOT_FOUND.of();
        }
    }

    /** 职级引用闸 (PER-1111 走 RefMapper, 口径对齐编辑表单) */
    public void checkJobLevelRef(Long levelId) {
        if (levelId == null || !refMapper.existsJobLevel(levelId)) {
            throw PersonnelErrorCode.JOB_LEVEL_NOT_FOUND.of();
        }
    }

    /** 工作地点引用闸 (PER-1112 走 RefMapper, 口径对齐编辑表单) */
    public void checkWorkPlaceRef(Long placeId) {
        if (placeId == null || !refMapper.existsWorkPlace(placeId)) {
            throw PersonnelErrorCode.WORK_PLACE_NOT_FOUND.of();
        }
    }

    /** 工号唯一闸: 未删行内唯一, 编辑排除自身 (空 = 未填不占位) */
    public void checkEmpNoUnique(String empNo, PersonnelEmployeeEntity self) {
        String value = OaTexts.blankToNull(empNo);
        if (value == null) {
            return;
        }
        var q = Wrappers.<PersonnelEmployeeEntity>lambdaQuery()
                .eq(PersonnelEmployeeEntity::getEmpNo, value);
        if (self != null) {
            q.ne(PersonnelEmployeeEntity::getId, self.getId());
        }
        if (employeeMapper.selectCount(q) > 0) {
            throw PersonnelErrorCode.EMP_NO_EXISTS.of(value);
        }
    }
}
