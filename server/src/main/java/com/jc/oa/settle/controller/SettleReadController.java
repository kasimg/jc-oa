package com.jc.oa.settle.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.settle.dto.MySettleAppliesReadResult;
import com.jc.oa.settle.dto.MySettleAppliesView;
import com.jc.oa.settle.dto.SettleAppliesReadResult;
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
 * 键名 = readKey = 现 policy 键, 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns};
 * 数据源与 {@link SettleQueryService} 同一 QueryService (B1a 两口一源先例, B9b 聚合退役后为唯一读轨),
 *行裁/fieldAcl 语义与聚合同链零漂移 (ReadGateParityTest)。
 * 三键行包勘察全键活零可砍 (Q-6 出口: bills 列表页吃材料份数/拆批/周期, 详请弹窗吃 logs/
 * payNoteLogs, apply 全键喂链卡/明细/月报现算), 端点直发现有 View 全量与聚合对拍逐字节;
 * urgeLogs 行保持 Map 形 (self 白名单 pm 谓词, B9b 复核维持, 见 SettleQueryService 类注)。
 * 行内 supplierName 为 Q-C 供应商显示格 (VISIBLE identity, 悬空回空串)。
 */
@Tag(name = "结算域", description = "结算申请/结算单/催办留痕 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SettleReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final SettleQueryService settleQueryService;
    private final SettleMyQueryService settleMyQueryService;

    @GetMapping("/settleApplies")
    @Operation(summary = "结算申请行集",
            description = "ReadGate 过闸 (mine scope 行裁); 行全键活零可砍直发; fieldAcl 序列化期 "
                    + "hide 照常生效 (supplierName 为 Q-C 显示格, VISIBLE 默认)")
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
            description = "ReadGate 过闸 (mine 角色按项目并集裁行: 所挂申请的项目任一可见即出, "
                    + "无申请/无项目不命中); 行全键活零可砍直发 (列表材料份数/拆批/周期 + 详情 logs/payNoteLogs 全活)")
    public ApiResult<SettleBillsReadResult> settleBills() {
        return ApiResult.ok(gate.page(BootstrapKeys.SETTLE_BILLS,
                settleQueryService.bills(), roles.current(), SettleBillsReadResult::new));
    }

    @GetMapping("/urgeLogs")
    @Operation(summary = "催办留痕行集",
            description = "ReadGate 过闸 (mine 角色整键不发 = MINE_DROP; supplier self 白名单行谓词 "
                    + "pm==sid 只放行「催我」的行); 行保持 Map 形")
    public ApiResult<SettleUrgeLogsReadResult> urgeLogs() {
        return ApiResult.ok(gate.page(BootstrapKeys.URGE_LOGS,
                settleQueryService.urgeLogs(), roles.current(), SettleUrgeLogsReadResult::new));
    }
}
