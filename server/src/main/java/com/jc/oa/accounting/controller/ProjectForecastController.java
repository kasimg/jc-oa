package com.jc.oa.accounting.controller;

import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.dto.AccountingConfirmRequest;
import com.jc.oa.accounting.dto.ForecastOriginalRequest;
import com.jc.oa.accounting.dto.ForecastRemainingRequest;
import com.jc.oa.accounting.dto.ProjectForecastReadResult;
import com.jc.oa.accounting.dto.ProjectForecastRowView;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.accounting.service.ProjectForecastQueryService;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目全期预估与经营核算端点:
 * GET /api/projectForecast (读键 projectForecast, ReadGate pageByProjectTabs 过闸出壳 {rows, hiddenColumns});
 * POST /api/projectForecast/{original,remaining,confirm} 均挂 projectForecast.edit 写点.
 * 收入侧预估/利润字段由 Jackson @Masked 按角色隐藏; 支出侧沿用执行侧可见口径.
 */
@Tag(name = "项目经营核算", description = "项目全期预估收支、调整历史与经营核算状态")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ProjectForecastController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final ProjectForecastQueryService queryService;
    private final ProjectAccountingWriteService writeService;

    @GetMapping("/projectForecast")
    @Operation(summary = "项目全期预估与经营核算行集",
            description = "可选 project 按项目编号; 不传返回全部非删项目 (scope=serverFiltered 按项目页签权限点裁行); "
                    + "含原始/已确认/剩余/最新预估、偏差、预计结余、结算缺失与经营核算状态")
    public ApiResult<ProjectForecastReadResult> projectForecast(
            @RequestParam(required = false) String project) {
        return ApiResult.ok(gate.pageByProjectTabs(ProjectAccountingConstants.KEY_FORECAST,
                queryService.rows(project), roles.current(), pointGate,
                ProjectForecastReadResult::new));
    }

    @RequiresPoint(ProjectAccountingConstants.EDIT_POINT)
    @PostMapping("/projectForecast/original")
    @Operation(summary = "录入项目原始预估",
            description = "收入/支出各自仅录入一次, 含业务依据; unknown=true 标为未知 (不用零补齐)")
    public ApiResult<ProjectForecastRowView> saveOriginal(@RequestBody ForecastOriginalRequest req) {
        return ApiResult.ok(writeService.saveOriginal(req));
    }

    @RequiresPoint(ProjectAccountingConstants.EDIT_POINT)
    @PostMapping("/projectForecast/remaining")
    @Operation(summary = "调整剩余预估",
            description = "只调整尚未确认部分; 每次追加金额/时间/操作人/依据, 保留历次调整历史")
    public ApiResult<ProjectForecastRowView> adjustRemaining(
            @RequestBody ForecastRemainingRequest req) {
        return ApiResult.ok(writeService.adjustRemaining(req));
    }

    @RequiresPoint(ProjectAccountingConstants.EDIT_POINT)
    @PostMapping("/projectForecast/confirm")
    @Operation(summary = "确认经营核算项",
            description = "确认收入/供应商成本/其他费用已确认 (含无此项); 三项齐全且工作结束即可核算完成")
    public ApiResult<ProjectForecastRowView> confirmItem(@RequestBody AccountingConfirmRequest req) {
        return ApiResult.ok(writeService.confirmItem(req));
    }
}
