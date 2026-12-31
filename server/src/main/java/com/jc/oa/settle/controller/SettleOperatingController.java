package com.jc.oa.settle.controller;

import com.jc.oa.common.file.DownloadSupport;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.dto.OperatingAnalysisReadResult;
import com.jc.oa.settle.dto.OperatingBoardQuery;
import com.jc.oa.settle.dto.OperatingExportRequest;
import com.jc.oa.settle.dto.OperatingOverviewReadResult;
import com.jc.oa.settle.dto.OperatingSavedViewReadResult;
import com.jc.oa.settle.dto.OperatingSavedViewRowView;
import com.jc.oa.settle.dto.OperatingViewDeleteRequest;
import com.jc.oa.settle.dto.OperatingViewSaveRequest;
import com.jc.oa.settle.service.OperatingSavedViewWriteService;
import com.jc.oa.settle.service.SettleOperatingAnalysisQueryService;
import com.jc.oa.settle.service.SettleOperatingExportService;
import com.jc.oa.settle.service.SettleOperatingQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 经营总览与多维经营分析读端点 (ticket 08; 全部经 ReadGate 出壳 {rows, hiddenColumns}):
 * GET /api/operatingOverview (项目行, 读键 operatingOverview, scope=serverFiltered 按项目页签权限点裁行);
 * GET /api/operatingSummary (四段汇总+供应商三口径+待归属/公共费用, 同读键, 服务内按项目页签裁项目);
 * GET /api/operatingAnalysis (多维视图/趋势/排名/成本构成/异常/同比环比, 读键 operatingAnalysis, 服务内按项目页签裁项目).
 * 供应商门户整键不发; 客户侧金额/收入预估/预计结余/客户全称由字段级 @Masked 按角色隐藏.
 */
@Tag(name = "经营总览与分析", description = "经营总览四段并列、多维经营分析、异常分类与财务对账口径对齐 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SettleOperatingController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final SettleOperatingQueryService queryService;
    private final SettleOperatingAnalysisQueryService analysisService;
    private final OperatingSavedViewWriteService savedViewService;
    private final SettleOperatingExportService exportService;

    @GetMapping("/operatingOverview")
    @Operation(summary = "经营总览项目行集",
            description = "periodType=month|quarter|year|custom|project (默认 month) + month/from/to 指定期间; "
                    + "统计期命中期间内有业务发生的所有项目 (含早期开工存量), 全期预估标 full_period 不逐月叠加; "
                    + "并列已确认收支/实际收付/期末待收待付与异常四类")
    public ApiResult<OperatingOverviewReadResult> overview(
            @RequestParam(required = false) String periodType,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String industry,
            @RequestParam(required = false) String owner,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String payer,
            @RequestParam(required = false) String asOf,
            @RequestParam(required = false) String accountingState) {
        return ApiResult.ok(gate.pageByProjectTabs(SettleOperatingConstants.KEY_OVERVIEW,
                queryService.overview(new OperatingBoardQuery(periodType, month, from, to, project,
                        customer, industry, owner, supplier, payer, asOf, accountingState)),
                roles.current(), pointGate, OperatingOverviewReadResult::new));
    }

    @GetMapping("/operatingSummary")
    @Operation(summary = "经营总览四段汇总",
            description = "与 operatingOverview 同读键/同筛选/同口径: 全期预估、已确认收支、实际收付、待收待付期末余额; "
                    + "逐笔供应商实付/供应商实付(项目口径)/供应商实际未付余额三口径分列; 待归属费用与公司公共费用独立列示")
    public ApiResult<OperatingOverviewReadResult> summary(
            @RequestParam(required = false) String periodType,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String industry,
            @RequestParam(required = false) String owner,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String payer,
            @RequestParam(required = false) String asOf,
            @RequestParam(required = false) String accountingState) {
        return ApiResult.ok(gate.page(SettleOperatingConstants.KEY_OVERVIEW,
                queryService.summary(new OperatingBoardQuery(periodType, month, from, to, project,
                        customer, industry, owner, supplier, payer, asOf, accountingState)),
                roles.current(), OperatingOverviewReadResult::new));
    }

    @GetMapping("/operatingAnalysis")
    @Operation(summary = "多维经营分析行集",
            description = "view=projectPnl|customerContribution|supplierSpend|fundingGap|abnormal|trend|costComposition; "
                    + "dimension=project|customer|supplier|industry|owner|expense; 本期/环比上期/同比去年三段指标 + rank; "
                    + "历史未知归属标待核实; 资金/成本视图独立列示待归属与公司公共费用")
    public ApiResult<OperatingAnalysisReadResult> analysis(
            @RequestParam(required = false) String view,
            @RequestParam(required = false) String dimension,
            @RequestParam(required = false) String periodType,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String industry,
            @RequestParam(required = false) String owner,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String payer,
            @RequestParam(required = false) String asOf,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String accountingState) {
        return ApiResult.ok(gate.page(SettleOperatingConstants.KEY_ANALYSIS,
                analysisService.analysis(view, dimension, sort,
                        new OperatingBoardQuery(periodType, month, from, to, project, customer,
                                industry, owner, supplier, payer, asOf, accountingState)),
                roles.current(), OperatingAnalysisReadResult::new));
    }

    @GetMapping("/operatingSavedViews")
    @Operation(summary = "个人经营视图行集",
            description = "读键 operatingSavedViews (仅当前会话用户行; 供应商门户整键不发)")
    public ApiResult<OperatingSavedViewReadResult> savedViews() {
        return ApiResult.ok(gate.page(SettleOperatingConstants.KEY_SAVED_VIEWS,
                savedViewService.list(), roles.current(), OperatingSavedViewReadResult::new));
    }

    @RequiresPoint(SettleOperatingConstants.VIEW_POINT)
    @PostMapping("/operatingView/save")
    @Operation(summary = "保存/重命名个人经营视图",
            description = "写点 operating.view; 按会话用户隔离, id 非空改名并覆盖筛选")
    public ApiResult<OperatingSavedViewRowView> savedViewSave(
            @RequestBody OperatingViewSaveRequest req) {
        return ApiResult.ok(savedViewService.save(req));
    }

    @RequiresPoint(SettleOperatingConstants.VIEW_POINT)
    @PostMapping("/operatingView/delete")
    @Operation(summary = "删除个人经营视图", description = "写点 operating.view; 仅本人视图可删")
    public ApiResult<Void> savedViewDelete(@RequestBody OperatingViewDeleteRequest req) {
        savedViewService.delete(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(SettleOperatingConstants.EXPORT_POINT)
    @PostMapping("/operating/export")
    @Operation(summary = "导出当前经营看板视图 xlsx",
            description = "写点 operating.export; 与当前筛选/口径/字段可见范围一致, hiddenColumns 不入表头/行")
    public ResponseEntity<Resource> operatingExport(@RequestBody OperatingExportRequest req) {
        SettleOperatingExportService.ExportFile file = exportService.export(req);
        return DownloadSupport.attachment(file.bytes(), file.fileName(),
                MediaType.APPLICATION_OCTET_STREAM);
    }
}
