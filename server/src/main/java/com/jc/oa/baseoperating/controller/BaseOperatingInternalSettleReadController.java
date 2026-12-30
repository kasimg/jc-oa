package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseInternalSettleDetailResult;
import com.jc.oa.baseoperating.dto.BaseInternalSettleLogsResult;
import com.jc.oa.baseoperating.dto.BaseInternalSettleOptionsResult;
import com.jc.oa.baseoperating.dto.BaseInternalSettlementsResult;
import com.jc.oa.baseoperating.service.BaseOperatingInternalSettleQueryService;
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
 * 基地内部结算月单、明细与更正留痕读端点（全部经 ReadGate 过闸）。
 */
@Tag(name = "基地经营-内部结算读", description = "内部结算月单列表 / 挂载明细参考量与可选项 / 详情 / 更正留痕")
@RestController
@RequestMapping("/api/base-operating/internal-settlement")
@RequiredArgsConstructor
public class BaseOperatingInternalSettleReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseOperatingInternalSettleQueryService queryService;

    @GetMapping("/list")
    @Operation(summary = "基地内部结算月单列表", description = "按基地或项目查询内部结算月单及未结算挂载项")
    public ApiResult<BaseInternalSettlementsResult> list(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String projectCode,
            @RequestParam(required = false) String ym,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String kw) {
        List<Object> rows = List.copyOf(queryService.list(baseId, projectCode, ym, status, kw));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_INTERNAL_SETTLEMENTS, rows,
                roles.current(), BaseInternalSettlementsResult::new));
    }

    @GetMapping("/options")
    @Operation(summary = "内部结算可选项与挂载计价明细参考量", description = "返回可选项目/基地及已挂载执行计价明细的当月日报原始量合计")
    public ApiResult<BaseInternalSettleOptionsResult> options(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String projectCode,
            @RequestParam(required = false) String ym) {
        List<Object> rows = List.of(queryService.options(baseId, projectCode, ym));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_INTERNAL_SETTLE_OPTIONS, rows,
                roles.current(), BaseInternalSettleOptionsResult::new));
    }

    @GetMapping("/detail")
    @Operation(summary = "内部结算月单详情", description = "返回月单汇总、挂载计价明细参考量、生效明细与更正留痕")
    public ApiResult<BaseInternalSettleDetailResult> detail(
            @RequestParam(required = false) Long settlementId,
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String projectCode,
            @RequestParam(required = false) String ym) {
        List<Object> rows = List.of(queryService.detail(settlementId, baseId, projectCode, ym));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_INTERNAL_SETTLE_DETAIL, rows,
                roles.current(), BaseInternalSettleDetailResult::new));
    }

    @GetMapping("/logs")
    @Operation(summary = "内部结算更正留痕", description = "查询月单明细追加/编辑/软删除前后快照与原因")
    public ApiResult<BaseInternalSettleLogsResult> logs(
            @RequestParam(required = false) Long settlementId,
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String projectCode,
            @RequestParam(required = false) String ym) {
        List<Object> rows = List.copyOf(queryService.logs(settlementId, baseId, projectCode, ym));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_INTERNAL_SETTLE_LOGS, rows,
                roles.current(), BaseInternalSettleLogsResult::new));
    }
}
