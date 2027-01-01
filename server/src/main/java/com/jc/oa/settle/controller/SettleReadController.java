package com.jc.oa.settle.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.settle.dto.MySettleAppliesReadResult;
import com.jc.oa.settle.dto.MySettleAppliesView;
import com.jc.oa.settle.dto.SettleAppliesReadResult;
import com.jc.oa.settle.dto.SettleBillTabsReadResult;
import com.jc.oa.settle.dto.SettleBillsReadResult;
import com.jc.oa.settle.dto.SettleUrgeLogsReadResult;
import com.jc.oa.settle.service.SettleMyQueryService;
import com.jc.oa.settle.service.SettleQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 结算域读端点 (B6, bootstrap 退役): GET /api/settleApplies、GET /api/settleBills、GET /api/urgeLogs、
 * GET /api/mySettleApplies (2026-12-14 结算记录按发起人隔离, scope=serverFiltered 行集在服务内定) ——
 * 键名 = readKey = 现 policy 键, 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns}.
 */
@Tag(name = "结算域", description = "结算申请/结算单/催办留痕 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SettleReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final SettleQueryService settleQueryService;
    private final SettleMyQueryService settleMyQueryService;

    @GetMapping("/settleApplies")
    @Operation(summary = "结算申请行集",
            description = "ReadGate 过闸 (serverFiltered, 供应商 self 白名单); 持 act:settle.record.all 全量, "
                    + "否则本人发起 ∪ 待审 ∪ 商务负责 ∪ 项目页签可见项目 (草稿仅保存人可见)")
    public ApiResult<SettleAppliesReadResult> settleApplies() {
        return ApiResult.ok(gate.page(BootstrapKeys.SETTLE_APPLIES,
                settleQueryService.applies(), roles.current(), SettleAppliesReadResult::new));
    }

    @GetMapping("/mySettleApplies")
    @Operation(summary = "结算记录按发起人隔离行集",
            description = "ReadGate 过闸 (denyBases=supplier 整键不发); tab=mine|pending|biz|all (缺省 mine; "
                    + "all 需 act:settle.record.all, 无点 STL-0037; 未知 tab STL-0038); rows 按签裁行, "
                    + "mine/pending/biz 为单号数组, 同一行可多桶同现; 行装配与 /api/settleApplies 同一套")
    public ApiResult<MySettleAppliesReadResult> mySettleApplies(@RequestParam(required = false) String tab) {
        MySettleAppliesView view = settleMyQueryService.myApplies(tab);
        return ApiResult.ok(gate.page(BootstrapKeys.MY_SETTLE_APPLIES, view.rows(), roles.current(),
                (rows, hidden) -> MySettleAppliesReadResult.of(rows, hidden, view)));
    }

    @GetMapping("/settleBills")
    @Operation(summary = "结算单行集",
            description = "ReadGate 过闸 (serverFiltered, 供应商 self 白名单); 内部用户持 act:settle.bill.all 全量, "
                    + "仅持 act:settle.bill.biz 限本人负责商务项目关联结算单, 两签均无返回空集")
    public ApiResult<SettleBillsReadResult> settleBills() {
        return ApiResult.ok(gate.page(BootstrapKeys.SETTLE_BILLS,
                settleQueryService.bills(), roles.current(), SettleBillsReadResult::new));
    }

    @GetMapping("/settleBillTabs")
    @Operation(summary = "结算单分签行集",
            description = "ReadGate 过闸 (denyBases=supplier 整键不发); tab=biz|all (不设 mine 签); "
                    + "biz 需 act:settle.bill.biz, all 需 act:settle.bill.all, 无点 STL-0037; 未知/缺失 STL-0038")
    public ApiResult<SettleBillTabsReadResult> settleBillTabs(@RequestParam(required = false) String tab) {
        return ApiResult.ok(gate.page(BootstrapKeys.SETTLE_BILL_TABS,
                settleQueryService.billTabs(tab), roles.current(), SettleBillTabsReadResult::new));
    }

    @GetMapping("/urgeLogs")
    @Operation(summary = "催办留痕行集",
            description = "ReadGate pageByProjectTabs (scope=serverFiltered: 持 act:project.tab.all 全量, "
                    + "否则按项目页签可见范围裁; supplier 走 ReadGate 隔离); 行保持 Map 形")
    public ApiResult<SettleUrgeLogsReadResult> urgeLogs() {
        RoleView role = roles.current();
        Object rows = role != null && !role.supplierSession()
                && pointGate.holds(ProjectTabScopeRules.TAB_ALL)
                ? settleQueryService.urgeLogs() : null;
        return ApiResult.ok(gate.page(BootstrapKeys.URGE_LOGS, rows, role,
                SettleUrgeLogsReadResult::new));
    }
}
