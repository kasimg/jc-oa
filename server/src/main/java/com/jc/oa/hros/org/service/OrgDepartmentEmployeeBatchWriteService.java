package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.OrgExcelConstants;
import com.jc.oa.hros.org.dto.DepartmentEmployeeBatchChangeRequest;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.mapper.OrgEmployeeRefMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

/**
 * 部门员工批量调动 (POST /api/org/department/employee-batch-change, 原站
 * v1/department/employee_batch_change): 校验目标部门启用 + 所选员工全部在职 + 非全员已在目标,
 * 然后发领域事件交人事域改挂。支持多选混部门 —— 原站界面从部门员工列表勾选, 不假设同源部门。
 * 已经是目标部门员工的 id 按幂等处理 (事件里照发, 人事域 update 同值无副作用)。
 */
@Service
@RequiredArgsConstructor
public class OrgDepartmentEmployeeBatchWriteService {

    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgEmployeeRefMapper employeeRefMapper;
    private final OrgDepartmentEmployeeNotifier notifier;

    @Transactional
    public void change(DepartmentEmployeeBatchChangeRequest req) {
        Long destId = requireOpenDestination(req.destId());
        List<Long> empIds = parseIds(req.empIds());
        if (empIds.isEmpty()) {
            throw OrgErrorCode.EMPLOYEE_BATCH_EMPTY.of();
        }
        LocalDate taskDate = parseTaskDate(req.taskDate());
        Map<Long, OrgEmployeeRefMapper.ActiveEmployeeRow> active = activeById();
        assertAllActive(empIds, active);
        if (allAlreadyInDestination(empIds, active, destId)) {
            throw OrgErrorCode.EMPLOYEE_BATCH_SAME_DEPARTMENT.of();
        }
        notifier.publish(destId, empIds, taskDate);
    }

    /** 目标部门必须存在且启用 (停用整棵子树都不可作调动目标) */
    private Long requireOpenDestination(String rawDestId) {
        Long destId = OrgIdUtils.parseOrNull(rawDestId);
        OrgDepartmentEntity dest = OrgErrorCode.DEPARTMENT_TARGET_INVALID.require(
                departmentQueryService.findOrNull(destId));
        if (OrgDepartmentStatusEnum.ofCode(dest.getStatus()) == OrgDepartmentStatusEnum.CLOSED) {
            throw OrgErrorCode.DEPARTMENT_TARGET_INVALID.of();
        }
        return destId;
    }

    /** id 入参归一: 空项跳过, 非数字整批拒 (EMP-1099), 去重保序 */
    private static List<Long> parseIds(List<String> rawIds) {
        if (CollectionUtils.isEmpty(rawIds)) {
            return List.of();
        }
        LinkedHashSet<Long> out = new LinkedHashSet<>();
        List<String> invalid = new ArrayList<>();
        for (String raw : rawIds) {
            if (!OaTexts.hasText(raw)) {
                continue;
            }
            Long id = OrgIdUtils.parseOrNull(raw);
            if (id == null) {
                invalid.add(OaTexts.trim(raw));
            } else {
                out.add(id);
            }
        }
        if (!invalid.isEmpty()) {
            throw OrgErrorCode.EMPLOYEE_BATCH_INVALID.of(
                    String.join(OrgExcelConstants.ID_LIST_SEPARATOR, invalid));
        }
        return List.copyOf(out);
    }

    private static LocalDate parseTaskDate(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw OrgErrorCode.EMPLOYEE_BATCH_DATE_INVALID.of();
        }
        return date;
    }

    /** 全量在职员工投影一次拉回按 id 建索引 (免 in 动态拼接) */
    private Map<Long, OrgEmployeeRefMapper.ActiveEmployeeRow> activeById() {
        Map<Long, OrgEmployeeRefMapper.ActiveEmployeeRow> out = new LinkedHashMap<>();
        for (OrgEmployeeRefMapper.ActiveEmployeeRow row : employeeRefMapper.activeEmployees()) {
            out.put(row.employeeId(), row);
        }
        return out;
    }

    private static void assertAllActive(List<Long> empIds,
            Map<Long, OrgEmployeeRefMapper.ActiveEmployeeRow> active) {
        List<String> missing = empIds.stream().filter(id -> !active.containsKey(id))
                .map(String::valueOf).toList();
        if (!missing.isEmpty()) {
            throw OrgErrorCode.EMPLOYEE_BATCH_INVALID.of(
                    String.join(OrgExcelConstants.ID_LIST_SEPARATOR, missing));
        }
    }

    private static boolean allAlreadyInDestination(List<Long> empIds,
            Map<Long, OrgEmployeeRefMapper.ActiveEmployeeRow> active, Long destId) {
        return empIds.stream()
                .allMatch(id -> Objects.equals(active.get(id).departmentId(), destId));
    }
}
