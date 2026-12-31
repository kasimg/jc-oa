package com.jc.oa.reconcile.controller;

import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.dto.ReconcileExceptionsReadResult;
import com.jc.oa.reconcile.service.ReconcileExceptionQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 跨月对账异常与待办中心读端点 (ticket 10; 经 ReadGate pageByProjectTabs 出壳 {rows, hiddenColumns}):
 * GET /api/reconcileExceptions 列表 (读键 reconcileExceptions, scope=serverFiltered 按项目页签权限点裁行,
 * 供应商整键不发); GET /api/reconcileExceptionDetail 详情 (同读键, 附项目时间线).
 */
@Tag(name = "项目对账", description = "跨月对账异常与待办中心 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReconcileExceptionController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final ReconcileExceptionQueryService queryService;

    @GetMapping("/reconcileExceptions")
    @Operation(summary = "跨月对账异常与待办行集",
            description = "读键 reconcileExceptions: 先开票待关联结算/客户已结算未开票/逐票结算开票差异/"
                    + "已开票未回款(账期内待办, 超过约定回款日次日逾期异常)/供应商已结算未成单/"
                    + "结算单未付清/累计超支; month 不裁历史事项, asOf 控制账期评估")
    public ApiResult<ReconcileExceptionsReadResult> reconcileExceptions(
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String checkStatus,
            @RequestParam(required = false) String progressStatus,
            @RequestParam(required = false) String onlyOpen,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String asOf) {
        RoleView role = roles.current();
        return ApiResult.ok(gate.pageByProjectTabs(ReconcileConstants.KEY_EXCEPTIONS,
                queryService.rows(kind, category, project, checkStatus, progressStatus, onlyOpen,
                        month, asOf, role),
                role, pointGate, ReconcileExceptionsReadResult::new));
    }

    @GetMapping("/reconcileExceptionDetail")
    @Operation(summary = "对账异常/待办详情",
            description = "与列表共用读键 reconcileExceptions; 返回单行及历史处理事件/确认快照/统一业务时间线; "
                    + "权限点、数据范围与字段脱敏与列表同步")
    public ApiResult<ReconcileExceptionsReadResult> reconcileExceptionDetail(
            @RequestParam(required = false) String key,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String asOf) {
        RoleView role = roles.current();
        return ApiResult.ok(gate.pageByProjectTabs(ReconcileConstants.KEY_EXCEPTIONS,
                queryService.detail(key, month, asOf, role), role, pointGate,
                ReconcileExceptionsReadResult::new));
    }
}
