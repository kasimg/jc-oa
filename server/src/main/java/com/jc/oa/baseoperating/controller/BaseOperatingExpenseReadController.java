package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingExpenseApTodoResult;
import com.jc.oa.baseoperating.dto.BaseOperatingExpenseCategoriesResult;
import com.jc.oa.baseoperating.dto.BaseOperatingExpenseDetailResult;
import com.jc.oa.baseoperating.dto.BaseOperatingExpensesResult;
import com.jc.oa.baseoperating.service.BaseOperatingExpenseQueryService;
import com.jc.oa.baseoperating.service.BaseOperatingExpenseQueryService.ApTodoResult;
import com.jc.oa.baseoperating.service.BaseOperatingExpenseQueryService.ExpenseListResult;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地支出、AP 付款待办与分类字典读端点（全部经 ReadGate 过闸，严格隔离基地范围与权限点）。
 */
@Tag(name = "基地经营-支出读", description = "基地支出分类字典 / 单基地支出列表与详情 / AP 付款待办")
@RestController
@RequestMapping("/api/base-operating/expense")
@RequiredArgsConstructor
public class BaseOperatingExpenseReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseOperatingExpenseQueryService queryService;

    @GetMapping("/categories")
    @Operation(summary = "基地支出分类字典", description = "返回预设及自建基地支出分类列表（不含自营工资）")
    public ApiResult<BaseOperatingExpenseCategoriesResult> categories(
            @RequestParam(required = false, defaultValue = "true") boolean includeDisabled) {
        List<Object> rows = List.copyOf(queryService.categories(includeDisabled));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_EXPENSE_CATEGORIES, rows,
                roles.current(), BaseOperatingExpenseCategoriesResult::new));
    }

    @GetMapping("/list")
    @Operation(summary = "单基地支出列表", description = "需付款审批单与仅备案直录列表，按基地访问范围隔离并分列金额汇总")
    public ApiResult<BaseOperatingExpensesResult> list(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Boolean needPayment,
            @RequestParam(required = false) Boolean voided,
            @RequestParam(required = false) Boolean hasDiff,
            @RequestParam(required = false) String kw) {
        ExpenseListResult result = queryService.expenses(
                baseId, month, categoryId, needPayment, voided, hasDiff, kw);
        List<Object> rows = List.copyOf(result.rows());
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_EXPENSES, rows, roles.current(),
                (r, h) -> new BaseOperatingExpensesResult(
                        r, h,
                        r == null ? null : result.payableTotal(),
                        r == null ? null : result.filingTotal(),
                        r == null ? null : result.netPaidTotal())));
    }

    @GetMapping("/ap-todo")
    @Operation(summary = "AP 基地支出付款待办", description = "直接查询有效需付款基地支出及收付流水差额，按跟进与对平状态动态展示")
    public ApiResult<BaseOperatingExpenseApTodoResult> apTodo(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) Boolean hasDiff,
            @RequestParam(required = false, defaultValue = "false") boolean includeStopped,
            @RequestParam(required = false, defaultValue = "false") boolean includeSettled,
            @RequestParam(required = false) String kw) {
        ApTodoResult result = queryService.apTodo(
                baseId, month, categoryId, paymentStatus, hasDiff, includeStopped, includeSettled, kw);
        List<Object> rows = List.copyOf(result.rows());
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_EXPENSE_AP_TODO, rows, roles.current(),
                (r, h) -> new BaseOperatingExpenseApTodoResult(
                        r, h,
                        r == null ? null : result.approvedTotal(),
                        r == null ? null : result.netPaidTotal(),
                        r == null ? null : result.diffTotal(),
                        r == null ? 0 : result.activeTodoCount())));
    }

    @GetMapping("/detail")
    @Operation(summary = "单基地支出详情", description = "返回支出详情、收付流水、留痕记录及复制原单重提快照（支持按 id 或 approvalFormId 查询）")
    public ApiResult<BaseOperatingExpenseDetailResult> detail(
            @RequestParam(required = false) Long id,
            @RequestParam(required = false) Long approvalFormId) {
        List<Object> rows = List.of(queryService.detail(id, approvalFormId));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_EXPENSE_DETAIL, rows,
                roles.current(), BaseOperatingExpenseDetailResult::new));
    }
}
