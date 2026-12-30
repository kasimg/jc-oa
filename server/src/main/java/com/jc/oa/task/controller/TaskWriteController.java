package com.jc.oa.task.controller;

import com.jc.oa.common.web.ApiResult;
import com.jc.oa.task.dto.TaskCompleteRequest;
import com.jc.oa.task.dto.TaskDispatchRequest;
import com.jc.oa.task.dto.TaskEditRequest;
import com.jc.oa.task.dto.TaskRetractRequest;
import com.jc.oa.task.dto.TaskWriteView;
import com.jc.oa.task.service.TaskWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务中心写端点: POST /api/task/&lt;action&gt;; HTTP 恒 200, 业务失败走 envelope code (TASK-1xxx)。
 *
 * <p>四端点<b>刻意不挂 @RequiresPoint</b> (进写闸 NO_GATE_PATHS + ArchUnit ALLOWLIST 双登记):
 * 用户 2026-10-30 拍板「发起任务对任何在职账号开放」, 谁能不能动某条任务由当事人业务闸判
 * (TaskWriteService 内 initiator_id/assignee_id 校验), 权限页配不出「谁能给谁派活」这类模板
 * —— 与审批解耦刀「指派即授权」同口径。回执 = 写后受影响行 (前端原地覆写, 不重拉列表)。</p>
 */
@Tag(name = "任务中心-写", description = "下发/编辑/完成/撤回")
@RestController
@RequestMapping("/api/task")
@RequiredArgsConstructor
public class TaskWriteController {

    private final TaskWriteService writeService;

    @PostMapping("/dispatch")
    @Operation(summary = "下发任务", description = "一人一行 (多选 = 同批多条独立任务); "
            + "目标人不存在或停用 TASK-1005, 超过 200 人 TASK-1016; 自记 = 目标人填自己; "
            + "没有期望完成时间却给了提醒规则 TASK-1020")
    public ApiResult<TaskWriteView> dispatch(@RequestBody TaskDispatchRequest req) {
        return ApiResult.ok(writeService.dispatch(req));
    }

    @PostMapping("/edit")
    @Operation(summary = "编辑任务", description = "只有发起人 (TASK-1011) 且进行中 (TASK-1010); "
            + "可改标题/说明/紧急程度/期望完成时间/提醒规则, 目标人不可改 (发错人 = 撤回重发); "
            + "清掉期望完成时间须一并清提醒规则, 否则 TASK-1020")
    public ApiResult<TaskWriteView> edit(@RequestBody TaskEditRequest req) {
        return ApiResult.ok(writeService.edit(req));
    }

    @PostMapping("/complete")
    @Operation(summary = "完成任务", description = "只有目标人 (TASK-1009) 且进行中 (TASK-1010); "
            + "完成备注一次性写入, 之后不可改")
    public ApiResult<TaskWriteView> complete(@RequestBody TaskCompleteRequest req) {
        return ApiResult.ok(writeService.complete(req));
    }

    @PostMapping("/retract")
    @Operation(summary = "撤回任务", description = "只有发起人 (TASK-1008); id 单条或 batchNo 整批 "
            + "(只撤进行中, 已完成原地保留); 整批无可撤行 TASK-1018")
    public ApiResult<TaskWriteView> retract(@RequestBody TaskRetractRequest req) {
        return ApiResult.ok(writeService.retract(req));
    }
}
