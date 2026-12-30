package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseExpenseCategoryDeleteRequest;
import com.jc.oa.baseoperating.dto.BaseExpenseCategorySaveRequest;
import com.jc.oa.baseoperating.dto.BaseExpenseCategoryToggleRequest;
import com.jc.oa.baseoperating.dto.BaseExpenseCategoryView;
import com.jc.oa.baseoperating.dto.BaseExpenseDetailView;
import com.jc.oa.baseoperating.dto.BaseExpenseFilingCreateRequest;
import com.jc.oa.baseoperating.dto.BaseExpenseFilingUpdateRequest;
import com.jc.oa.baseoperating.dto.BaseExpenseFilingVoidRequest;
import com.jc.oa.baseoperating.dto.BaseExpenseFollowUpRequest;
import com.jc.oa.baseoperating.dto.BaseExpensePayableVoidRequest;
import com.jc.oa.baseoperating.dto.BaseExpensePaymentAddRequest;
import com.jc.oa.baseoperating.service.BaseExpenseCategoryWriteService;
import com.jc.oa.baseoperating.service.BaseExpensePaymentWriteService;
import com.jc.oa.baseoperating.service.BaseExpenseWriteService;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地支出分类字典、仅备案直录、AP 收付流水与财务软作废写端点。
 */
@Tag(name = "基地经营-支出写", description = "基地支出分类维护 / 仅备案直录 / 收付流水登记、跟进切换与财务软作废")
@RestController
@RequestMapping("/api/base-operating/expense")
@RequiredArgsConstructor
public class BaseOperatingExpenseWriteController {

    private final BaseExpenseCategoryWriteService categoryWriteService;
    private final BaseExpenseWriteService expenseWriteService;
    private final BaseExpensePaymentWriteService paymentWriteService;

    @PostMapping("/category/save")
    @RequiresPoint(BaseOperatingConstants.POINT_EXPENSE)
    @Operation(summary = "保存基地支出分类", description = "新增或修改分类名称与排序（禁止自营工资）")
    public ApiResult<BaseExpenseCategoryView> saveCategory(
            @Valid @RequestBody BaseExpenseCategorySaveRequest req) {
        return ApiResult.ok(categoryWriteService.save(req.id(), req.name(), req.sortNum()));
    }

    @PostMapping("/category/toggle")
    @RequiresPoint(BaseOperatingConstants.POINT_EXPENSE)
    @Operation(summary = "启停基地支出分类", description = "停用或重新启用分类，历史单据保留原值")
    public ApiResult<BaseExpenseCategoryView> toggleCategory(
            @Valid @RequestBody BaseExpenseCategoryToggleRequest req) {
        return ApiResult.ok(categoryWriteService.toggle(req.id(), req.enabled()));
    }

    @PostMapping("/category/delete")
    @RequiresPoint(BaseOperatingConstants.POINT_EXPENSE)
    @Operation(summary = "删除基地支出分类", description = "未引用分类逻辑删除；已引用分类拦截仅可停用")
    public ApiResult<Void> deleteCategory(
            @Valid @RequestBody BaseExpenseCategoryDeleteRequest req) {
        categoryWriteService.delete(req.id());
        return ApiResult.ok(null);
    }

    @PostMapping("/filing/create")
    @RequiresPoint(BaseOperatingConstants.POINT_EXPENSE)
    @Operation(summary = "新增仅备案直录支出", description = "直接登记无需付款的已付费用，单列不进 AP")
    public ApiResult<BaseExpenseDetailView> createFiling(
            @Valid @RequestBody BaseExpenseFilingCreateRequest req) {
        return ApiResult.ok(expenseWriteService.createFiling(req));
    }

    @PostMapping("/filing/update")
    @RequiresPoint(BaseOperatingConstants.POINT_EXPENSE)
    @Operation(summary = "修改仅备案直录支出", description = "留痕修改备案字段，严禁修改需付款审批冻结单")
    public ApiResult<BaseExpenseDetailView> updateFiling(
            @Valid @RequestBody BaseExpenseFilingUpdateRequest req) {
        return ApiResult.ok(expenseWriteService.updateFiling(req));
    }

    @PostMapping("/filing/void")
    @RequiresPoint(BaseOperatingConstants.POINT_EXPENSE)
    @Operation(summary = "软作废仅备案直录支出", description = "原因必填，保留留痕；需付款支出作废不走此入口")
    public ApiResult<BaseExpenseDetailView> voidFiling(
            @Valid @RequestBody BaseExpenseFilingVoidRequest req) {
        return ApiResult.ok(expenseWriteService.voidFiling(req));
    }

    @PostMapping("/payment/add")
    @RequiresPoint(BaseOperatingConstants.POINT_PAYMENT)
    @Operation(summary = "追加基地支出收付流水", description = "append-only 登记正数付款或负数退款/冲减，按流水号防重，有差额自动恢复跟进")
    public ApiResult<BaseExpenseDetailView> addPayment(
            @Valid @RequestBody BaseExpensePaymentAddRequest req) {
        return ApiResult.ok(paymentWriteService.addPayment(req));
    }

    @PostMapping("/follow-up")
    @RequiresPoint(BaseOperatingConstants.POINT_PAYMENT)
    @Operation(summary = "切换基地支出跟进状态", description = "停止跟进或恢复跟进；停止仅隐藏当时差额，不改付款进度与差额筛选")
    public ApiResult<BaseExpenseDetailView> setFollowUp(
            @Valid @RequestBody BaseExpenseFollowUpRequest req) {
        return ApiResult.ok(paymentWriteService.setFollowUp(req));
    }

    @PostMapping("/payable/void")
    @RequiresPoint(BaseOperatingConstants.POINT_PAYMENT)
    @Operation(summary = "财务软作废需付款基地支出", description = "仅财务付款权限且尚无任何流水时可软作废，与首笔流水并发互斥")
    public ApiResult<BaseExpenseDetailView> voidPayable(
            @Valid @RequestBody BaseExpensePayableVoidRequest req) {
        return ApiResult.ok(paymentWriteService.voidPayable(req));
    }
}
