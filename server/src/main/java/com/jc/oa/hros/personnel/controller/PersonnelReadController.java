package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.EmployeeDetailReadResult;
import com.jc.oa.hros.personnel.dto.EmployeeStatsReadResult;
import com.jc.oa.hros.personnel.dto.EmployeesReadResult;
import com.jc.oa.hros.personnel.service.PersonnelEmployeeQueryService;
import com.jc.oa.hros.personnel.util.PersonnelFilterUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人事域员工读端点: /employees (含 /employees/facets)、/employee、/employee-stats。
 */
@Tag(name = "人事-员工", description = "花名册分页/员工详情/在职状态统计 (读)")
@RestController
@RequestMapping("/api/personnel")
@RequiredArgsConstructor
public class PersonnelReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PersonnelEmployeeQueryService employeeQueryService;

    @GetMapping("/employees")
    @Operation(summary = "花名册分页列表")
    public ApiResult<EmployeesReadResult> employees(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String workStatus,
            @RequestParam(required = false) String workType,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEES,
                employeeQueryService.page(keyword, OrgIdUtils.parseOrNull(departmentId),
                        PersonnelFilterUtils.parseStatusesOrNull(workStatus),
                        PersonnelFilterUtils.parseStatusOrNull(workType),
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), EmployeesReadResult::new));
    }

    @GetMapping("/employees/facets")
    @Operation(summary = "员工分页列交叉分面")
    public ApiResult<EmployeesReadResult> employeeFacets(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String workStatus,
            @RequestParam(required = false) String workType,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEES,
                employeeQueryService.facets(keyword, OrgIdUtils.parseOrNull(departmentId),
                        PersonnelFilterUtils.parseStatusesOrNull(workStatus),
                        PersonnelFilterUtils.parseStatusOrNull(workType),
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), EmployeesReadResult::new));
    }

    @GetMapping("/employee")
    @Operation(summary = "员工详情")
    public ApiResult<EmployeeDetailReadResult> detail(@RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEE,
                employeeQueryService.detail(OrgIdUtils.parseOrNull(id)),
                roles.current(), EmployeeDetailReadResult::new));
    }

    @GetMapping("/employee-stats")
    @Operation(summary = "人员状态统计")
    public ApiResult<EmployeeStatsReadResult> stats() {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEE_STATS,
                employeeQueryService.statusStats(), roles.current(), EmployeeStatsReadResult::new));
    }
}
