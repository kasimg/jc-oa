package com.jc.oa.report.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.dto.WorkReportFacetsReadResult;
import com.jc.oa.report.dto.WorkReportsReadResult;
import com.jc.oa.report.service.WorkReportQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作汇报读端点: GET /api/work-report / GET /api/work-report/facets —— 键名 = readKey = policy 键
 * {@link ReportConstants#READ_KEY}, 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns, context, access}。
 *
 * <p>五视图由 {@code tab} 一个参数表达 (mine 我交的 / received 我收到的 / today 填报上下文 /
 * dept 部门汇报 / all 全员汇报; 旧 stats 全员统计随 D21 下线), dept/all 支持周期范围+关键字+表头筛选/排序+分页。
 * 供应商基线整键不发 (policy denyBases), 此时 context/access 一并置空。</p>
 */
@Tag(name = "工作汇报", description = "工作汇报 (工作日报) 列表/填报上下文 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class WorkReportReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final WorkReportQueryService query;

    @GetMapping("/work-report")
    @Operation(summary = "工作汇报行集", description = "ReadGate 过闸; tab=mine(默认)/received/today/dept/all; "
            + "today 随行带填报上下文; dept/all 支持 startDate/endDate/keyword/departmentId/colFilters/sort/page/size "
            + "(rows=PageView, 含提交人部门列)")
    public ApiResult<WorkReportsReadResult> workReport(
            @RequestParam(required = false) String tab,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        WorkReportQueryService.WorkReportPage pageResult = query.page(
                tab, startDate, endDate, keyword, departmentId, colFilters, sortKey, sortDir, page, size);
        return ApiResult.ok(gate.page(ReportConstants.READ_KEY, pageResult.rows(), roles.current(),
                (rows, cols) -> new WorkReportsReadResult(rows, cols,
                        rows == null ? null : pageResult.context(),
                        rows == null ? null : pageResult.access())));
    }

    @GetMapping("/work-report/facets")
    @Operation(summary = "工作汇报列交叉分面", description = "限 tab=dept/all; 跳过 facetCol 自身条件计算联动候选项与命中数, "
            + "共享主列表筛选与部门子树范围, limit 默认并封顶 200")
    public ApiResult<WorkReportFacetsReadResult> workReportFacets(
            @RequestParam(required = false) String tab,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(ReportConstants.READ_KEY,
                query.facets(tab, startDate, endDate, keyword, departmentId,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), WorkReportFacetsReadResult::new));
    }
}
