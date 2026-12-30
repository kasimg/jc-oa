package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingSelfTaskDailyLogsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingSelfTasksResult;
import com.jc.oa.baseoperating.service.BaseOperatingSelfTaskQueryService;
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
 * 员工自助：本人基地经营任务只读端点（经 ReadGate 过闸，服务端强制本人隔离，仅限 OPERATING 任务）。
 * 写日报直接复用当事人业务闸端点 POST /api/base/task/daily（不传 empId）。
 */
@Tag(name = "基地经营-员工自助任务读", description = "本人基地经营任务与月度明细/量结、本人单格修改/代改留痕")
@RestController
@RequestMapping("/api/base-operating/self-tasks")
@RequiredArgsConstructor
public class BaseOperatingSelfTaskReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseOperatingSelfTaskQueryService selfTaskQueryService;

    @GetMapping
    @Operation(summary = "我的基地经营任务", description = "服务端按会话身份反查本人参与过的全部 OPERATING 任务"
            + "（含已退出/已结束只读历史），解除组织子树过滤，严格只返本人产量与本人量结结果")
    public ApiResult<BaseOperatingSelfTasksResult> list(@RequestParam(required = false) String ym) {
        List<Object> rows = List.copyOf(selfTaskQueryService.selfTasks(ym));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_SELF_TASKS, rows,
                roles.current(), BaseOperatingSelfTasksResult::new));
    }

    @GetMapping("/daily-logs")
    @Operation(summary = "我的单格修改留痕", description = "仅返回本人在指定 OPERATING 任务与日期的修改/负责人代改记录"
            + "（结构上不接收 empId 参数）")
    public ApiResult<BaseOperatingSelfTaskDailyLogsResult> dailyLogs(
            @RequestParam long taskId,
            @RequestParam String date) {
        List<Object> rows = List.copyOf(selfTaskQueryService.selfDailyLogs(taskId, date));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_SELF_TASK_DAILY_LOGS, rows,
                roles.current(), BaseOperatingSelfTaskDailyLogsResult::new));
    }
}
