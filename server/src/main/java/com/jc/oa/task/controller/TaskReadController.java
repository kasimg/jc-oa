package com.jc.oa.task.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.task.TaskConstants;
import com.jc.oa.task.dto.TasksReadResult;
import com.jc.oa.task.service.TaskQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务中心读端点: GET /api/tasks —— 键名 = readKey = policy 键 {@link TaskConstants#READ_KEY},
 * 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns, counts}。
 *
 * <p>三视图由 {@code tab} 一个参数表达 (recv 我收到的 / init 我发起的 / all 全部任务),
 * 行集与统计卡一次返回; 详情抽屉不再单开端点 (提醒计划随行下发)。供应商基线整键不发
 * (policy denyBases), 此时统计卡一并置空 —— 不发行却发数字等于半个泄口。</p>
 */
@Tag(name = "任务中心", description = "任务 (待办) 列表与统计 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TaskReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final TaskQueryService query;

    @GetMapping("/tasks")
    @Operation(summary = "任务行集", description = "ReadGate 过闸; tab=recv(默认)/init/all "
            + "(all 需 act:task.manage), status 三态筛选, keyword 标题/说明/双方姓名模糊; "
            + "排序 进行中→紧急→快到期的在前; 随行带出批内进度与提醒计划")
    public ApiResult<TasksReadResult> tasks(@RequestParam(required = false) String tab,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        TaskQueryService.TasksPage page = query.page(tab, status, keyword);
        return ApiResult.ok(gate.page(TaskConstants.READ_KEY, page.rows(), roles.current(),
                (rows, cols) -> new TasksReadResult(rows, cols, rows == null ? null : page.counts())));
    }
}
