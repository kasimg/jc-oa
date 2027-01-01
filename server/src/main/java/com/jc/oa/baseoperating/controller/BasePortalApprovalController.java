package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BasePortalApprovalBatchRequest;
import com.jc.oa.baseoperating.dto.BasePortalApprovalTasksResult;
import com.jc.oa.baseoperating.dto.BasePortalApprovalYieldResult;
import com.jc.oa.baseoperating.service.BasePortalApprovalWriteService;
import com.jc.oa.baseoperating.service.BasePortalApprovalWriteService.BatchReviewView;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 统一审批台控制器（04 号工单：产量审批与任务审批双同构接口）。
 */
@Tag(name = "基地门户-统一审批台", description = "产量审批与任务审批查询及批量通过/驳回（强制基地隔离与负责人兜底校验）")
@RestController
@RequestMapping("/api/base-portal/approvals")
@RequiredArgsConstructor
public class BasePortalApprovalController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BasePortalApprovalWriteService approvalService;

    @GetMapping("/yield")
    @Operation(summary = "获取产量审批矩阵记录", description = "按 (zone=2, base_id) 隔离并按任务负责人裁剪，基地负责人/总部看全部")
    public ApiResult<BasePortalApprovalYieldResult> listYield(
            @RequestParam Long baseId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String kw) {
        List<Object> rows = List.copyOf(
                approvalService.listYieldApprovals(baseId, startDate, endDate, projectId, status, kw));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_APPROVAL_YIELD, rows,
                roles.current(), BasePortalApprovalYieldResult::new));
    }

    @PostMapping("/yield/batch")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_LEGACY_TASK_MANAGE,
        BaseOperatingConstants.POINT_VIEW
    })
    @Operation(summary = "批量通过或驳回产量审批", description = "通过即写入 posted_at 生效入账；项目暂停/结束仍允许审完在途 pending 记录")
    public ApiResult<BatchReviewView> batchReviewYield(
            @Valid @RequestBody BasePortalApprovalBatchRequest req) {
        return ApiResult.ok(approvalService.batchReviewYield(req));
    }

    @GetMapping("/tasks")
    @Operation(summary = "获取任务审批（领取申请）矩阵记录", description = "按 (zone=2, base_id) 隔离并按任务负责人裁剪，基地负责人/总部看全部")
    public ApiResult<BasePortalApprovalTasksResult> listTasks(
            @RequestParam Long baseId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String kw) {
        List<Object> rows = List.copyOf(
                approvalService.listTaskApprovals(baseId, startDate, endDate, projectId, status, kw));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_APPROVAL_TASKS, rows,
                roles.current(), BasePortalApprovalTasksResult::new));
    }

    @PostMapping("/tasks/batch")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_LEGACY_TASK_MANAGE,
        BaseOperatingConstants.POINT_VIEW
    })
    @Operation(summary = "批量通过或驳回任务领取申请", description = "驳回必填原因；项目暂停/结束仍允许审完在途 pending 记录")
    public ApiResult<BatchReviewView> batchReviewTasks(
            @Valid @RequestBody BasePortalApprovalBatchRequest req) {
        return ApiResult.ok(approvalService.batchReviewTasks(req));
    }
}
