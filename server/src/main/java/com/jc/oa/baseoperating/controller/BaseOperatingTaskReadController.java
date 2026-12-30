package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingTaskDailyLogsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingTaskDetailResult;
import com.jc.oa.baseoperating.dto.BaseOperatingTaskOptionsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingTaskReconResult;
import com.jc.oa.baseoperating.dto.BaseOperatingTasksResult;
import com.jc.oa.baseoperating.service.BaseOperatingTaskQueryService;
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
 * 基地经营任务、考勤并排核对与版本化量结读端点（全部经 ReadGate 过闸）。
 */
@Tag(name = "基地经营-任务读", description = "基地经营任务列表 / 建任务可选项 / 详情与量结版本 / 考勤并排核对 / 日报留痕")
@RestController
@RequestMapping("/api/base-operating/tasks")
@RequiredArgsConstructor
public class BaseOperatingTaskReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseOperatingTaskQueryService queryService;

    @GetMapping("/list")
    @Operation(summary = "基地经营任务列表", description = "支持按基地或项目查询 OPERATING 任务（老基地管理页已隔离隐藏）")
    public ApiResult<BaseOperatingTasksResult> list(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String projectCode,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String kw) {
        List<Object> rows = List.copyOf(queryService.tasks(baseId, projectCode, status, kw));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_TASKS, rows,
                roles.current(), BaseOperatingTasksResult::new));
    }

    @GetMapping("/options")
    @Operation(summary = "建任务与成员可选项", description = "基地侧仅返回已挂载本基地的执行计价明细；人员返回是否外部临时支援标记")
    public ApiResult<BaseOperatingTaskOptionsResult> options(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String projectCode) {
        List<Object> rows = List.of(queryService.options(baseId, projectCode));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_TASK_OPTIONS, rows,
                roles.current(), BaseOperatingTaskOptionsResult::new));
    }

    @GetMapping("/detail")
    @Operation(summary = "基地经营任务详情", description = "返回任务、成员（含外部支援警示）、历次量结版本与逐日产量快照")
    public ApiResult<BaseOperatingTaskDetailResult> detail(@RequestParam long taskId) {
        List<Object> rows = List.of(queryService.detail(taskId));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_TASK_DETAIL, rows,
                roles.current(), BaseOperatingTaskDetailResult::new));
    }

    @GetMapping("/reconciliation")
    @Operation(summary = "考勤与日报并排核对", description = "无门禁高亮考勤状态与日报产量差异，展示当月量结状态与版本")
    public ApiResult<BaseOperatingTaskReconResult> reconciliation(
            @RequestParam long taskId,
            @RequestParam(required = false) String ym) {
        List<Object> rows = List.of(queryService.reconciliation(taskId, ym));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_TASK_RECON, rows,
                roles.current(), BaseOperatingTaskReconResult::new));
    }

    @GetMapping("/daily-logs")
    @Operation(summary = "单格日报修改留痕", description = "查询指定成员指定日期的日报修改历史")
    public ApiResult<BaseOperatingTaskDailyLogsResult> dailyLogs(
            @RequestParam long taskId,
            @RequestParam long empId,
            @RequestParam String date) {
        List<Object> rows = List.copyOf(queryService.dailyLogs(taskId, empId, date));
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_TASK_DAILY_LOGS, rows,
                roles.current(), BaseOperatingTaskDailyLogsResult::new));
    }
}
