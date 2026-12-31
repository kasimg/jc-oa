package com.jc.oa.expense.controller;

import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.expense.ExpenseConstants;
import com.jc.oa.expense.dto.ExpensesReadResult;
import com.jc.oa.expense.service.ExpenseQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 费用域读端点 (ticket 05): GET /api/expenses —— 经 ReadGate pageByProjectTabs 出壳 {rows, hiddenColumns};
 * 待归属与公司公共费用按 kind 字段独立列示 (项目专项/待归属/公共), scope=serverFiltered 按项目页签权限点裁行.
 */
@Tag(name = "费用登记", description = "项目专项费用/待归属费用/公司公共费用行集 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ExpenseReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final ExpenseQueryService queryService;

    @GetMapping("/expenses")
    @Operation(summary = "费用行集",
            description = "kind 可选 (project/pending/public 或展示词); project 可选项目编号; month 可选费用归属月")
    public ApiResult<ExpensesReadResult> expenses(@RequestParam(required = false) String kind,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.pageByProjectTabs(ExpenseConstants.KEY_EXPENSES,
                queryService.rows(kind, project, month), roles.current(), pointGate,
                ExpensesReadResult::new));
    }
}
