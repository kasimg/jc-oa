package com.jc.oa.demand.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.dto.DemandDetailReadResult;
import com.jc.oa.demand.dto.DemandDetailView;
import com.jc.oa.demand.dto.DemandFacetsReadResult;
import com.jc.oa.demand.dto.DemandStatsReadResult;
import com.jc.oa.demand.dto.DemandStatsView;
import com.jc.oa.demand.dto.DemandView;
import com.jc.oa.demand.dto.DemandsReadResult;
import com.jc.oa.demand.service.DemandQueryService;
import com.jc.oa.demand.service.DemandStatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 需求管理读端点: GET /api/demand (列表) / GET /api/demand/facets (分面) / GET /api/demand/detail (详情)。
 *
 * <p>两键 {@link DemandConstants#READ_KEY} / {@link DemandConstants#READ_KEY_DETAIL} 均经
 * {@link ReadGate} 过闸出壳 {rows, hiddenColumns}; 供应商基线整键不发 (policy denyBases)。
 * 三视图 (mine/assigned/all) 与详情当事人闸在 {@link DemandQueryService} 内做 —— 读键只管
 * 「键发不发」, 谁能看全部/看哪张单是服务端裁行的事。</p>
 */
@Tag(name = "需求管理", description = "需求列表与详情 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class DemandReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final DemandQueryService query;
    private final DemandStatsService stats;

    @GetMapping("/demand")
    @Operation(summary = "需求列表", description = "ReadGate 过闸; tab=mine(默认)/assigned/all "
            + "(all 需 act:demand.manage, 否则 DEMAND-1011); status/category/keyword/colFilters/sort 筛选 + 分页")
    public ApiResult<DemandsReadResult> demands(
            @RequestParam(required = false) String tab,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        PageView<DemandView> rows = query.page(tab, status, category, keyword,
                colFilters, sortKey, sortDir, page, size);
        return ApiResult.ok(gate.page(DemandConstants.READ_KEY, rows, roles.current(),
                DemandsReadResult::new));
    }

    @GetMapping("/demand/facets")
    @Operation(summary = "需求列表列交叉分面", description = "跳过 facetCol 自身条件计算联动候选项与命中数, "
            + "共享主列表筛选与当事人可见范围, limit 默认并封顶 200")
    public ApiResult<DemandFacetsReadResult> demandFacets(
            @RequestParam(required = false) String tab,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(DemandConstants.READ_KEY,
                query.facets(tab, status, category, keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), DemandFacetsReadResult::new));
    }

    @GetMapping("/demand/detail")
    @Operation(summary = "需求详情", description = "仅提交人/受理人/admin 可读 (否则统一 "
            + "COMMON-0002 不可见 = 不存在); 随行下发流水时间线与留言, 逾期未验收现算标记")
    public ApiResult<DemandDetailReadResult> demandDetail(@RequestParam Long id) {
        DemandDetailView view = query.detail(id);
        DemandDetailReadResult out = gate.page(DemandConstants.READ_KEY_DETAIL,
                List.of(view), roles.current(), DemandDetailReadResult::new);
        if (!(out.rows() instanceof List<?> rows) || rows.isEmpty()) throw CommonErrorCode.NOT_FOUND.of();
        return ApiResult.ok(out);
    }

    @GetMapping("/demand/stats")
    @Operation(summary = "月度统计", description = "ReadGate 过闸 (读键 demandStats); month=yyyy-MM (缺省当月), "
            + "handlerId 仅管理点可指名 (其余只认本人, 指名他人 DEMAND-1011); 口径见任务计划 §3.2")
    public ApiResult<DemandStatsReadResult> stats(
            @RequestParam(required = false) String month,
            @RequestParam(required = false) Long handlerId) {
        DemandStatsView view = stats.monthly(month, handlerId);
        return ApiResult.ok(gate.page(DemandConstants.READ_KEY_STATS, view, roles.current(),
                DemandStatsReadResult::new));
    }
}