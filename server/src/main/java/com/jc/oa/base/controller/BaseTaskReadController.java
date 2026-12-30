package com.jc.oa.base.controller;

import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.dto.BaseFillOverviewResult;
import com.jc.oa.base.dto.BaseSettleReconResult;
import com.jc.oa.base.dto.BaseTaskDailyLogResult;
import com.jc.oa.base.dto.BaseTaskDailyResult;
import com.jc.oa.base.dto.BaseTaskSettleResult;
import com.jc.oa.base.dto.BaseTaskViewResult;
import com.jc.oa.base.dto.BaseTasksResult;
import com.jc.oa.base.service.BaseOverviewQueryService;
import com.jc.oa.base.service.BaseTaskQueryService;
import com.jc.oa.common.base.OaTime;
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
 * 基地任务读端点: GET /api/base/tasks | task-view | task-dailies | task-settles
 * | fill-overview | settle-recon | task-daily-log (V238 后三个 = 填报总览/点结对账/单格历史, leader 闸)。
 * 经 ReadGate 过闸出壳; 「我的任务」tab = 在册成员当事人视图, 行级数据域照常裁。
 */
@Tag(name = "基地任务", description = "基地任务行集/详情/日报/月度结算 (读)")
@RestController
@RequestMapping("/api/base")
@RequiredArgsConstructor
public class BaseTaskReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseTaskQueryService query;
    private final BaseOverviewQueryService overviewQuery;

    @GetMapping("/tasks")
    @Operation(summary = "任务行集", description = "tab=byProject(默认, ?projectCode= 项目编号)/byBase"
            + "(?baseId=)/mine(我的任务); status 三态筛选; 数据域随行")
    public ApiResult<BaseTasksResult> tasks(@RequestParam(required = false) String tab,
            @RequestParam(required = false) String projectCode,
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) Integer status) {
        List<Object> rows = List.copyOf(query.tasks(tab, projectCode, baseId, status));
        return ApiResult.ok(gate.page(BaseConstants.READ_KEY_TASK, rows, roles.current(),
                BaseTasksResult::new));
    }

    @GetMapping("/task-view")
    @Operation(summary = "任务详情壳", description = "?id=; 任务行 (计价组合/保底量随行) "
            + "+ 成员区间 + 量结留痕快照 + 各月量结 (含人明细)")
    public ApiResult<BaseTaskViewResult> view(@RequestParam Long id) {
        List<Object> rows = List.of(query.view(id));
        return ApiResult.ok(gate.page(BaseConstants.READ_KEY_VIEW, rows, roles.current(),
                BaseTaskViewResult::new));
    }

    @GetMapping("/task-dailies")
    @Operation(summary = "任务日报月历", description = "?taskId=&ym=(默认本月); 人×日一行, "
            + "单量 (V233 一任务一单位)")
    public ApiResult<BaseTaskDailyResult> dailies(@RequestParam Long taskId,
            @RequestParam(required = false) String ym) {
        List<Object> rows = List.copyOf(query.dailies(taskId, ym));
        return ApiResult.ok(gate.page(BaseConstants.READ_KEY_DAILY, rows, roles.current(),
                BaseTaskDailyResult::new));
    }

    @GetMapping("/task-settles")
    @Operation(summary = "月度量结", description = "?taskId=; 各月: 点结人/合计超量值 "
            + "+ 人明细 (当月超量值, 点结冻结)")
    public ApiResult<BaseTaskSettleResult> settles(@RequestParam Long taskId) {
        List<Object> rows = List.copyOf(query.settles(taskId));
        return ApiResult.ok(gate.page(BaseConstants.READ_KEY_SETTLE, rows, roles.current(),
                BaseTaskSettleResult::new));
    }

    // ---------- 填报总览 + 点结对账 (V238; 权限 = 任务 leader 闸, service 过) ----------

    @GetMapping("/fill-overview")
    @Operation(summary = "填报总览", description = "?taskId=&kw=&from=&to=(区间空 = 当月; "
            + "taskId 空 = leader 名下全部任务/admin 全部); 组头 = 任务+态+保底量+预估量+已报合计, "
            + "行 = 人×任务 (填报天数/缺填天数/合计量/修改次数) + 人×日明细 (量+锁态)")
    public ApiResult<BaseFillOverviewResult> overview(@RequestParam(required = false) Long taskId,
            @RequestParam(required = false) String kw,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        List<Object> rows = List.copyOf(overviewQuery.overview(taskId, kw,
                OaTime.parseDate(from), OaTime.parseDate(to)));
        return ApiResult.ok(gate.page(BaseConstants.READ_KEY_FILL_OVERVIEW, rows,
                roles.current(), BaseFillOverviewResult::new));
    }

    @GetMapping("/settle-recon")
    @Operation(summary = "点结对账", description = "?taskId=&ym=(默认当月); 全员×日矩阵 + "
            + "Σ量/超量折算 (保底按当前 floorQty 现算 = 点结时刻语义) + 每人考勤出勤 vs "
            + "填报天数对照 (查无月报行 = 未落档, attendDays null); 组级头随壳带出")
    public ApiResult<BaseSettleReconResult> recon(@RequestParam Long taskId,
            @RequestParam(required = false) String ym) {
        BaseOverviewQueryService.ReconData data = overviewQuery.recon(taskId, ym);
        return ApiResult.ok(gate.page(BaseConstants.READ_KEY_SETTLE_RECON,
                List.copyOf(data.rows()), roles.current(),
                (r, h) -> new BaseSettleReconResult(r, h, data.task(), data.ym(),
                        data.settled(), data.floorQty())));
    }

    @GetMapping("/task-daily-log")
    @Operation(summary = "单格修改历史", description = "?taskId=&empId=&date=(yyyy-MM-dd); "
            + "留痕明细 (旧量→新量/自改·代改/操作人/时刻, 时刻升序, append-only 改回原值两条如实并排); "
            + "▲历史浮层懒加载, leader 闸同总览")
    public ApiResult<BaseTaskDailyLogResult> dailyLog(@RequestParam Long taskId,
            @RequestParam Long empId, @RequestParam String date) {
        List<Object> rows = List.copyOf(overviewQuery.dailyHistories(taskId, empId,
                OaTime.parseDate(date)));
        return ApiResult.ok(gate.page(BaseConstants.READ_KEY_DAILY_LOG, rows,
                roles.current(), BaseTaskDailyLogResult::new));
    }
}
