package com.jc.oa.common.job.controller;

import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.dto.JobRequest;
import com.jc.oa.common.job.service.JobQueryService;
import com.jc.oa.common.job.service.JobWriteService;
import com.jc.oa.common.job.dto.JobView;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 定时任务管理端点 (2026-11-14 定时任务刀): 系统管理 → 定时任务页签的后端面。
 *
 * <p>路径照 sysadmin 域既有扁平动词风格 (user-create/user-update 同形: POST + body 带 id),
 * 不用路径变量 —— 与同域十几个端点一致, 前端封装也走同一套 apiGet/apiPost。</p>
 *
 * <p>读面走 {@code @PreAuthorize} (红线 3: @RequiresPoint 只管写); 读键非行集读键,
 * 照 SysadminController 进 ReadEndpointArchTest 豁免。</p>
 */
@Tag(name = "定时任务", description = "任务开关/频率/参数/手动执行/执行历史")
@RestController
@RequestMapping("/api/sysadmin")
@RequiredArgsConstructor
public class JobAdminController {

    private final JobQueryService queryService;
    private final JobWriteService writeService;

    @GetMapping("/jobs")
    @Operation(summary = "任务列表", description = "含 cron/开关/参数/上次与下次执行")
    @PreAuthorize("@perm.has('sysadmin.job')")
    public ApiResult<JobView.ListResult> list() {
        return ApiResult.ok(queryService.list());
    }

    @GetMapping("/job-runs")
    @Operation(summary = "执行历史", description = "按任务查最近 100 条, id 倒序")
    @PreAuthorize("@perm.has('sysadmin.job')")
    public ApiResult<JobView.RunListResult> runs(@RequestParam Long jobId) {
        return ApiResult.ok(queryService.runs(jobId));
    }

    @PostMapping("/job-update")
    @Operation(summary = "编辑任务", description = "cron/enabled/params 三字段, 只传改动的; 改 cron 重算下次触发")
    @RequiresPoint(JobConstants.JOB_MANAGE_POINT)
    public ApiResult<JobView.Row> update(@Valid @RequestBody JobRequest.UpdateRequest req) {
        return ApiResult.ok(writeService.update(req.id(), new JobRequest.Update(req.cron(), req.enabled(),
                req.params())));
    }

    @PostMapping("/job-run")
    @Operation(summary = "立即执行", description = "异步提交即返回, 结果进执行历史")
    @RequiresPoint(JobConstants.JOB_MANAGE_POINT)
    public ApiResult<Void> run(@Valid @RequestBody JobRequest.Run req) {
        writeService.run(req.id());
        return ApiResult.ok(null);
    }
}
