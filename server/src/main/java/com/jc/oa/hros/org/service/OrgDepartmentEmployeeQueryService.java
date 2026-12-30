package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.DepartmentEmployeeView;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.enums.OrgEmployeeWorkStatusEnum;
import com.jc.oa.hros.org.mapper.OrgEmployeeRefMapper;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门直属员工读服务 (GET /api/org/department/employees, 原站 v1/department/employee_list):
 * 只出在职 (试用/正式/待离职) 且直属该部门的员工; 岗位名按 id 批量反查, 禁逐行 N+1。
 * 敏感列 (手机/邮箱/证件) 不取 —— 组织侧只用身份与归属展示。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgDepartmentEmployeeQueryService {

    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgEmployeeRefMapper employeeRefMapper;
    private final OrgPositionMapper positionMapper;

    /** 行集 (departmentId 查无同折 ORG-1001; 非数字等同查无) */
    public List<DepartmentEmployeeView> list(String rawDepartmentId) {
        Long departmentId = OrgIdUtils.parseOrNull(rawDepartmentId);
        OrgErrorCode.DEPARTMENT_NOT_FOUND.require(departmentQueryService.findOrNull(departmentId));
        List<OrgEmployeeRefMapper.ActiveEmployeeRow> rows =
                employeeRefMapper.activeByDepartment(departmentId);
        Map<Long, String> positionNames = positionNames(rows);
        return rows.stream().map(row -> new DepartmentEmployeeView(
                row.employeeId(),
                OaTexts.text(row.empNo()),
                OaTexts.text(row.empName()),
                positionNames.getOrDefault(row.positionId(), OaConstants.EMPTY),
                OrgEmployeeWorkStatusEnum.textOf(row.workStatus()))).toList();
    }

    /** 岗位 id → 名称 (空外键跳过; 一次性批量反查) */
    private Map<Long, String> positionNames(List<OrgEmployeeRefMapper.ActiveEmployeeRow> rows) {
        Set<Long> ids = new LinkedHashSet<>();
        for (OrgEmployeeRefMapper.ActiveEmployeeRow row : rows) {
            if (Objects.nonNull(row.positionId())) {
                ids.add(row.positionId());
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgPositionEntity position : positionMapper.selectBatchIds(ids)) {
            out.put(position.getId(), OaTexts.text(position.getName()));
        }
        return out;
    }
}
