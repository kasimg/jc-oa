package com.jc.oa.expense.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.expense.ExpenseConstants;
import com.jc.oa.expense.dto.ExpenseAttributeRequest;
import com.jc.oa.expense.dto.ExpenseCorrectRequest;
import com.jc.oa.expense.dto.ExpenseLinkRequest;
import com.jc.oa.expense.dto.ExpensePayRequest;
import com.jc.oa.expense.dto.ExpenseRefundRequest;
import com.jc.oa.expense.dto.ExpenseRowView;
import com.jc.oa.expense.dto.ExpenseSaveRequest;
import com.jc.oa.expense.service.ExpenseWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 费用写端点 (ticket 05): 财务直接登记/归属调整/更正/退款/收付/凭证关联;
 * 全部挂 cost.edit 点 (沿用既有「维护成本」权限面), 写后回读行与 GET /api/expenses 同形.
 */
@Tag(name = "费用登记", description = "项目专项费用/待归属费用/公司公共费用维护")
@RestController
@RequestMapping("/api/expense")
@RequiredArgsConstructor
public class ExpenseController {

    private final ExpenseWriteService writeService;

    @RequiresPoint(ExpenseConstants.EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "登记费用", description = "kind=project/pending/public; 项目专项确认后立即计入其他应付")
    public ApiResult<ExpenseRowView> save(@RequestBody ExpenseSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(ExpenseConstants.EDIT_POINT)
    @PostMapping("/attribute")
    @Operation(summary = "归属调整", description = "待归属费用确认承担方转项目/公司公共, 或项目/月份更正")
    public ApiResult<ExpenseRowView> attribute(@RequestBody ExpenseAttributeRequest req) {
        return ApiResult.ok(writeService.attribute(req));
    }

    @RequiresPoint(ExpenseConstants.EDIT_POINT)
    @PostMapping("/correct")
    @Operation(summary = "费用更正", description = "更正金额/发生日期/类别/对方/事由, 原因必填并留痕")
    public ApiResult<ExpenseRowView> correct(@RequestBody ExpenseCorrectRequest req) {
        return ApiResult.ok(writeService.correct(req));
    }

    @RequiresPoint(ExpenseConstants.EDIT_POINT)
    @PostMapping("/refund")
    @Operation(summary = "费用退款", description = "关联原费用按退款金额调减有效金额, 原因必填并留痕")
    public ApiResult<ExpenseRowView> refund(@RequestBody ExpenseRefundRequest req) {
        return ApiResult.ok(writeService.refund(req));
    }

    @RequiresPoint(ExpenseConstants.EDIT_POINT)
    @PostMapping("/pay")
    @Operation(summary = "实际收付登记", description = "按真实收付日期记录实际收付金额, 现金流按此日期")
    public ApiResult<ExpenseRowView> pay(@RequestBody ExpensePayRequest req) {
        return ApiResult.ok(writeService.pay(req));
    }

    @RequiresPoint(ExpenseConstants.EDIT_POINT)
    @PostMapping("/link")
    @Operation(summary = "关联凭证", description = "关联发票/项目报销单/其他补充凭证; 同一笔费用只计一次成本")
    public ApiResult<ExpenseRowView> link(@RequestBody ExpenseLinkRequest req) {
        return ApiResult.ok(writeService.link(req));
    }
}
