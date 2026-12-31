package com.jc.oa.reim.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.reim.ReimConstants;
import com.jc.oa.reim.dto.ReimTabsReadResult;
import com.jc.oa.reim.dto.ReimbursementsReadResult;
import com.jc.oa.reim.service.ReimQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 报销域读端点 (B8b, bootstrap 退役): GET /api/reimbursements —— 键名 = readKey = 现 policy 键,
 * 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns}; 数据源与 {@link ReimQueryService}
 * 同一 {@link ReimQueryService} (B1a 两口一源先例, B9b 聚合退役后为唯一读轨)
 * scope=mine 行谓词经 RowProjView.proj 接驳 (与聚合 narrow 同内核); 行内 proj/node/account
 * 均为服务端已解析, projName 为 B8b Q-C 项目显示格 (VISIBLE identity)。
 */
@Tag(name = "报销管理", description = "报销单聚合行集 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReimReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final ReimQueryService queryService;

    @GetMapping("/reimbursements")
    @Operation(summary = "报销单行集",
            description = "ReadGate 过闸 (serverFiltered: 按 act:reim.tab.* 与分签读口同源收口); 行包 17 键 (Q-6 砍 "
                    + "account/rdCat/rdProj 三零消费死键, 聚合/写回读详情 View 全量不动; "
                    + "approvalFormId 供抽屉发票双读, 杂项修复刀); "
                    + "created_at DESC, id DESC (列表页顶部最新); logs 正序随行 (A8)")
    public ApiResult<ReimbursementsReadResult> reimbursements() {
        return ApiResult.ok(gate.page(ReimConstants.KEY_REIMBURSEMENTS,
                queryService.scopedListRows(), roles.current(), ReimbursementsReadResult::new));
    }

    @GetMapping("/reimTabs")
    @Operation(summary = "报销页签行集",
            description = "tab=mine|all: 服务内判点 (act:reim.tab.<tab>, 无点 REIM-0010; "
                    + "非法/缺 tab REIM-0009) + 按签裁行 (ReimbursementsRowView 同 /api/reimbursements); ReadGate 过闸, "
                    + "hiddenColumns 沿用 reimbursements 口径")
    public ApiResult<ReimTabsReadResult> reimTabs(@RequestParam(required = false) String tab) {
        return ApiResult.ok(gate.page(ReimConstants.KEY_REIM_TABS,
                queryService.tabRows(tab), roles.current(), ReimTabsReadResult::new));
    }
}
