package com.jc.oa.hros.payroll.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollOpLogsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.service.PayrollConfigTableQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 薪酬操作记录读端点 (原设置层读面收窄: 企业设置/最低工资读端点随 V271 两表退役, op-logs 保留)。
 * 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns}; 读键 readAcl=["*"] scope=all (对齐域内既有读口径)。
 */
@Tag(name = "薪酬-操作记录查询", description = "薪酬操作记录分页读 (原 V150 设置层读面收窄)")
@RestController
@RequestMapping({"/api/payroll", "/api/payroll-confidential"})
@RequiredArgsConstructor
public class PayrollOpLogReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PayrollConfigTableQueryService configTableQuery;

    @GetMapping("/op-logs")
    @Operation(summary = "薪酬操作记录分页", description = "module 等值过滤 (非法值同未筛选); id 倒序; "
            + "行含模块/动作词面与操作人快照")
    public ApiResult<PayrollOpLogsReadResult> opLogs(PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_OP_LOGS,
                configTableQuery.opLogs(PayrollConstants.KEY_OP_LOGS, q.module(),
                        q.colFilters(), q.sortKey(), q.sortDir(), page, size),
                roles.current(), PayrollOpLogsReadResult::new));
    }
}