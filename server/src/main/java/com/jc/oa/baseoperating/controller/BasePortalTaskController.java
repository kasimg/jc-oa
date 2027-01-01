package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BasePortalTaskBatchClaimRequest;
import com.jc.oa.baseoperating.dto.BasePortalTaskSaveRequest;
import com.jc.oa.baseoperating.dto.BasePortalTasksResult;
import com.jc.oa.baseoperating.service.BasePortalTaskWriteService;
import com.jc.oa.baseoperating.service.BasePortalTaskWriteService.BatchClaimView;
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
 * 基地门户任务读/写端点（02 号工单：去班组化、项目状态同步、角色裁剪与幂等批量领取）。
 */
@Tag(name = "基地门户-任务", description = "基地任务列表（按角色裁剪）、新建任务与批量领取任务")
@RestController
@RequestMapping("/api/base-portal/tasks")
@RequiredArgsConstructor
public class BasePortalTaskController {

    /** 新建任务回执 */
    public record TaskCreateView(long id) {
    }

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BasePortalTaskWriteService taskService;

    @GetMapping
    @Operation(summary = "获取基地门户任务列表", description = "强制 (zone=2, base_id) 隔离并按四类角色裁剪可见视角")
    public ApiResult<BasePortalTasksResult> list(
            @RequestParam Long baseId,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String kw) {
        List<Object> rows = List.copyOf(taskService.listTasks(baseId, scope, status, kw));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_TASKS, rows,
                roles.current(), BasePortalTasksResult::new));
    }

    @PostMapping
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_PROJECT_PARTY,
        BaseOperatingConstants.POINT_PROJECT_PRICE,
        BaseOperatingConstants.POINT_LEGACY_TASK_MANAGE
    })
    @Operation(summary = "新建基地门户任务", description = "强制绑定唯一项目、执行计价明细与任务负责人，绩效规则可留空推迟补入")
    public ApiResult<TaskCreateView> create(@Valid @RequestBody BasePortalTaskSaveRequest req) {
        return ApiResult.ok(new TaskCreateView(taskService.createTask(req)));
    }

    @PostMapping("/batch-claim")
    @Operation(summary = "批量领取进行中任务", description = "服务端幂等去重并拦截暂停/已结束项目，记录领取日期")
    public ApiResult<BatchClaimView> batchClaim(@Valid @RequestBody BasePortalTaskBatchClaimRequest req) {
        return ApiResult.ok(taskService.batchClaim(req));
    }
}
