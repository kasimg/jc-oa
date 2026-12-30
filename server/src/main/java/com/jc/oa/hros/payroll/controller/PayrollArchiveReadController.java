package com.jc.oa.hros.payroll.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollArchiveGridReadResult;
import com.jc.oa.hros.payroll.dto.PayrollArchiveReadResult;
import com.jc.oa.hros.payroll.dto.PayrollArchivesReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSettlementsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.service.PayrollArchiveGridQueryService;
import com.jc.oa.hros.payroll.service.PayrollArchiveGridTableQueryService;
import com.jc.oa.hros.payroll.service.PayrollArchiveQueryService;
import com.jc.oa.hros.payroll.service.PayrollArchiveTableQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 薪资档案/结算读端点 (刀2 V151; B9b 唯一读轨): GET /api/payroll/archives|archive|
 * settlements 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns}; 读键 readAcl=["*"] scope=all
 * (对齐域内既有读口径)。
 */
@Tag(name = "薪酬-员工薪资查询", description = "薪资档案/离职结算读 (刀2)")
@RestController
@RequestMapping({"/api/payroll", "/api/payroll-confidential"})
@RequiredArgsConstructor
public class PayrollArchiveReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PayrollArchiveQueryService queryService;
    private final PayrollArchiveTableQueryService archiveTableQuery;
    private final PayrollArchiveGridTableQueryService archiveGridTableQuery;

    @GetMapping("/archive-grid")
    @Operation(summary = "薪资档案基准值表格", description = "groupId 必填; year/month 缺省当月; "
            + "keyword 员工姓名模糊 / departmentId 员工直接所属部门等值; 两者同时给取交集; "
            + "行 = 组内在册且数据范围内的成员 (分页), 列 = 组模板内启用「固定值 + 基准值」项目; "
            + "格无个人值回落项目统一金额 (unified=true); monthLocked = 所选月本组任一单据已确认锁定; "
            + "csvText = 全量行导出 (不受分页); 组查无 SAL-1020 / 生效年月不合法 SAL-1126")
    public ApiResult<PayrollArchiveGridReadResult> archiveGrid(
            PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        PayrollArchiveGridQueryService.GridPage data = archiveGridTableQuery.archiveGrid(
                PayrollConstants.KEY_ARCHIVE_GRID, OrgIdUtils.parseOrNull(q.groupId()),
                intOrNull(q.year()), intOrNull(q.month()), q.keyword(),
                OrgIdUtils.parseOrNull(q.departmentId()), q.colFilters(), q.sortKey(), q.sortDir(),
                page, size);
        return ApiResult.ok(gate.page(PayrollConstants.KEY_ARCHIVE_GRID, data.rows(), roles.current(),
                (r, h) -> new PayrollArchiveGridReadResult(r, h, data.columns(), data.monthLocked(),
                        data.csvText())));
    }

    @GetMapping("/archives")
    @Operation(summary = "薪资档案分页", description = "keyword 员工名模糊; 一员工一行: 当前生效版本"
            + "月工资标准 + 版本数; 无版本员工不出行")
    public ApiResult<PayrollArchivesReadResult> archives(PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_ARCHIVES,
                archiveTableQuery.archives(PayrollConstants.KEY_ARCHIVES, q.keyword(),
                        q.colFilters(), q.sortKey(), q.sortDir(), page, size),
                roles.current(), PayrollArchivesReadResult::new));
    }

    @GetMapping("/archive")
    @Operation(summary = "单员工档案详情", description = "员工信息列 (入职/转正/在职状态) + "
            + "版本历史倒序逐项明细; 员工查无/非数字 SAL-1030")
    public ApiResult<PayrollArchiveReadResult> archive(@RequestParam(required = false) String employeeId) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_ARCHIVE,
                queryService.archiveDetail(OrgIdUtils.parseOrNull(employeeId)),
                roles.current(), PayrollArchiveReadResult::new));
    }

    @GetMapping("/settlements")
    @Operation(summary = "离职结算分页", description = "keyword 员工名模糊; id 倒序; 行含入职/转正/"
            + "离职日期与结算日/应结总额")
    public ApiResult<PayrollSettlementsReadResult> settlements(PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_SETTLEMENTS,
                archiveTableQuery.settlements(PayrollConstants.KEY_SETTLEMENTS, q.keyword(),
                        q.colFilters(), q.sortKey(), q.sortDir(), page, size),
                roles.current(), PayrollSettlementsReadResult::new));
    }

    /** 读侧年/月参数: 非数字/空 = null (SAL-1126 值域闸由 service validator 判) */
    private Integer intOrNull(String raw) {
        Long value = OrgIdUtils.parseOrNull(raw);
        return value == null ? null : value.intValue();
    }
}
