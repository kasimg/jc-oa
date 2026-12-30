package com.jc.oa.settle.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.settle.dto.SettleBizSummaryReadResult;
import com.jc.oa.settle.dto.SettleCustomerCycleSaveRequest;
import com.jc.oa.settle.dto.SettleCustomerCycleView;
import com.jc.oa.settle.dto.SettleCustomerMonthsReadResult;
import com.jc.oa.settle.dto.SettleCustomerMoveRequest;
import com.jc.oa.settle.dto.SettleCustomerReadResult;
import com.jc.oa.settle.dto.SettleCustomerSaveRequest;
import com.jc.oa.settle.dto.SettleCustomerView;
import com.jc.oa.settle.dto.SettleProjectSummaryReadResult;
import com.jc.oa.settle.service.SettleCustomerCycleWriteService;
import com.jc.oa.settle.service.SettleCustomerMonthMoveWriteService;
import com.jc.oa.settle.service.SettleCustomerMonthsQueryService;
import com.jc.oa.settle.service.SettleCustomerQueryService;
import com.jc.oa.settle.service.SettleCustomerWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 客户结算与商务视角聚合端点 (2026-12-18):
 * GET /api/settleCustomer、GET /api/settleCustomerMonths、GET /api/settleProjectSummary、
 * GET /api/settleBizSummary 读全部经 ReadGate 过闸;
 * POST /api/settle/customer-save 走业务闸 requireBizViewer (biz_owners + 获项目显式授权的财务 + admin,
 * NO_GATE_PATHS 登记, 不新增权限点)。
 */
@Tag(name = "结算管理", description = "客户结算录改 + 项目/商务视角结算聚合 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SettleCustomerController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final SettleCustomerQueryService queryService;
    private final SettleCustomerWriteService writeService;
    private final SettleCustomerMonthMoveWriteService monthMoveService;
    private final SettleCustomerCycleWriteService cycleWriteService;
    private final SettleCustomerMonthsQueryService monthsQueryService;

    @GetMapping("/settleCustomer")
    @Operation(summary = "客户结算读口",
            description = "读键 settleCustomer (denyBases=supplier, scope=serverFiltered); 服务先判 requireBizViewer; "
                    + "无记录按当前客户侧组合行铺模板, 有记录读快照")
    public ApiResult<SettleCustomerReadResult> settleCustomer(
            @RequestParam(required = false) String project, @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.page(BootstrapKeys.SETTLE_CUSTOMER, queryService.customerView(project, month),
                roles.current(), SettleCustomerReadResult::new));
    }

    @GetMapping("/settleCustomerMonths")
    @Operation(summary = "客户结算月份列表读口",
            description = "读键 settleCustomerMonths (denyBases=supplier, scope=serverFiltered); "
                    + "服务先判 requireBizViewer; 项目开始月至当月逐月倒序 + exists/total/updatedAt")
    public ApiResult<SettleCustomerMonthsReadResult> settleCustomerMonths(
            @RequestParam(required = false) String project) {
        return ApiResult.ok(gate.page(BootstrapKeys.SETTLE_CUSTOMER_MONTHS,
                monthsQueryService.months(project), roles.current(), SettleCustomerMonthsReadResult::new));
    }

    @GetMapping("/settleProjectSummary")
    @Operation(summary = "PM 视角结算聚合",
            description = "读键 settleProjectSummary (denyBases=supplier, scope=serverFiltered); "
                    + "项目→客户环节→执行环节供应商侧树, 无客户字段")
    public ApiResult<SettleProjectSummaryReadResult> settleProjectSummary(
            @RequestParam(required = false) String project, @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.page(BootstrapKeys.SETTLE_PROJECT_SUMMARY,
                queryService.projectSummary(project, month), roles.current(),
                SettleProjectSummaryReadResult::new));
    }

    @GetMapping("/settleBizSummary")
    @Operation(summary = "商务视角结算聚合",
            description = "读键 settleBizSummary (denyBases=supplier, scope=serverFiltered); "
                    + "服务先判 requireBizViewer; 同 PM 树 + 客户金额/差额/客户明细")
    public ApiResult<SettleBizSummaryReadResult> settleBizSummary(
            @RequestParam(required = false) String project, @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.page(BootstrapKeys.SETTLE_BIZ_SUMMARY,
                queryService.bizSummary(project, month), roles.current(),
                SettleBizSummaryReadResult::new));
    }

    @PostMapping("/settle/customer-save")
    @Operation(summary = "客户结算期保存/更正",
            description = "业务闸 requireBizViewer (biz_owners + 获项目显式授权的财务 + admin) 在 service; "
                    + "项目×归属月仅一张客户结算 (已有有效记录只允许按原记录更正), "
                    + "更正敏感字段必填原因并写时间线")
    public ApiResult<SettleCustomerView> customerSave(@RequestBody SettleCustomerSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @PostMapping("/settle/customer-move-month")
    @Operation(summary = "客户结算调整归属月",
            description = "业务闸 requireBizViewer 在 service; 独立迁至未录入月 (目标已有记录 STL-0063 "
                    + "引导手动更正), 保留原实际期间/明细/说明/创建信息及发票关系, 原月扣减目标月增加")
    public ApiResult<SettleCustomerView> customerMoveMonth(
            @RequestBody SettleCustomerMoveRequest req) {
        return ApiResult.ok(monthMoveService.move(req));
    }

    @PostMapping("/settle/customer-cycle-save")
    @Operation(summary = "客户结算周期保存",
            description = "业务闸 requireBizViewer (项目为界); 项目默认周期 (自然月/跨月区间/手动指定)")
    public ApiResult<SettleCustomerCycleView> customerCycleSave(
            @RequestBody SettleCustomerCycleSaveRequest req) {
        return ApiResult.ok(cycleWriteService.save(req));
    }
}
