package com.jc.oa.hros.org.service;

import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 部门员工批量调动事实分发器 (原站 v1/department/employee_batch_change 语义):
 * 组织域只声明「这批在职员工改挂到目标部门」, 不直接改 hros_employee。
 * 与 {@link OrgDepartmentMergeNotifier} 同因 —— 员工表的写方是人事域, 跨域写走分发器
 * (承接域实现 {@link OrgFactHandler} 登记), 调动事务内同事务直调, 承接失败则调动整体回滚。
 * (2026-11-06 事件统一刀: 原 Spring 广播形态收敛为分发器直调, 语义等价。)
 */
@Component
@RequiredArgsConstructor
public class OrgDepartmentEmployeeNotifier {

    private final List<OrgFactHandler> handlers;

    /** 调动事实 (taskDate 只随事实下传, 一期不落库: 员工表无生效日期列) */
    public record DepartmentEmployeesMoved(Long destId, List<Long> empIds, LocalDate taskDate) {
    }

    /** 校验通过后分发; 同事务直调, 承接失败调动整体回滚 */
    public void publish(Long destId, List<Long> empIds, LocalDate taskDate) {
        DepartmentEmployeesMoved fact = new DepartmentEmployeesMoved(destId, List.copyOf(empIds), taskDate);
        handlers.forEach(h -> h.onDepartmentEmployeesMoved(fact));
    }
}
