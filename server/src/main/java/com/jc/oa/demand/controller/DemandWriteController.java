package com.jc.oa.demand.controller;

import com.jc.oa.common.file.DownloadSupport;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.dto.DemandCommentRequest;
import com.jc.oa.demand.dto.DemandCreateRequest;
import com.jc.oa.demand.dto.DemandEditRequest;
import com.jc.oa.demand.dto.DemandFinishRequest;
import com.jc.oa.demand.dto.DemandProxyCreateRequest;
import com.jc.oa.demand.dto.DemandReasonRequest;
import com.jc.oa.demand.dto.DemandReassignRequest;
import com.jc.oa.demand.dto.DemandVerifyRequest;
import com.jc.oa.demand.dto.DemandView;
import com.jc.oa.demand.service.DemandExportService;
import com.jc.oa.demand.service.DemandWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 需求管理写端点: POST /api/demand/&lt;action&gt;; HTTP 恒 200, 业务失败走 envelope
 * code (DEMAND-1xxx)。
 *
 * <p>十三端点全挂 {@link RequiresPoint} (use 提交/编辑/撤回/留言/退回/验收, handle 受理/驳回/完成,
 * manage 改派/强制完成/代录/导出) + 服务内当事人闸: 权限点管「能不能调」, 谁动这条单由
 * {@code DemandWriteService} 的提交人/受理人/管理点判 (错误码 DEMAND-1001~1013)。
 * 回执 = 写后受影响行 ({@code DemandView}, 前端原地覆写)。</p>
 */
@Tag(name = "需求管理-写", description = "提交/编辑/撤回/受理/驳回/完成/退回/验收/留言/改派/强制完成/代录")
@RestController
@RequestMapping("/api/demand")
@RequiredArgsConstructor
public class DemandWriteController {

    private final DemandWriteService writeService;
    private final DemandExportService exportService;

    @RequiresPoint(DemandConstants.USE_POINT)
    @PostMapping("/create")
    @Operation(summary = "提交需求", description = "提交人 = 会话人, 受理人必填指定 (不存在/停用 DEMAND-1009); "
            + "分类命中 demandCat (DEMAND-1008); 生成 XQ-YYYYMMDD-NNN 单号并通知受理人")
    public ApiResult<DemandView> create(@RequestBody DemandCreateRequest req) {
        return ApiResult.ok(writeService.create(req));
    }

    @RequiresPoint(DemandConstants.USE_POINT)
    @PostMapping("/edit")
    @Operation(summary = "编辑需求", description = "只有提交人 (否则 DEMAND-1002) 且只有待受理 "
            + "(受理后 DEMAND-1003, 终态 DEMAND-1010); 写 edit 流水, 不通知")
    public ApiResult<DemandView> edit(@RequestBody DemandEditRequest req) {
        return ApiResult.ok(writeService.edit(req));
    }

    @RequiresPoint(DemandConstants.USE_POINT)
    @PostMapping("/cancel")
    @Operation(summary = "撤回需求", description = "0→5, 提交人或 admin, 理由必填 (DEMAND-1007); 不通知")
    public ApiResult<DemandView> cancel(@RequestBody DemandReasonRequest req) {
        return ApiResult.ok(writeService.cancel(req));
    }

    @RequiresPoint(DemandConstants.HANDLE_POINT)
    @PostMapping("/accept")
    @Operation(summary = "受理需求", description = "0→1, 只有受理人或 admin (否则 DEMAND-1001); "
            + "accepted_at 落库, 通知提交人")
    public ApiResult<DemandView> accept(@RequestBody DemandReasonRequest req) {
        return ApiResult.ok(writeService.accept(req));
    }

    @RequiresPoint(DemandConstants.HANDLE_POINT)
    @PostMapping("/reject")
    @Operation(summary = "驳回需求", description = "0→4, 只有受理人或 admin, 理由必填 (DEMAND-1007); 通知提交人")
    public ApiResult<DemandView> reject(@RequestBody DemandReasonRequest req) {
        return ApiResult.ok(writeService.reject(req));
    }

    @RequiresPoint(DemandConstants.HANDLE_POINT)
    @PostMapping("/finish")
    @Operation(summary = "完成需求", description = "1→2, 只有受理人或 admin; 处理说明必填 (DEMAND-1004)、"
            + "工作量档位必填 (DEMAND-1005); 通知提交人待验收")
    public ApiResult<DemandView> finish(@RequestBody DemandFinishRequest req) {
        return ApiResult.ok(writeService.finish(req));
    }

    @RequiresPoint(DemandConstants.USE_POINT)
    @PostMapping("/return")
    @Operation(summary = "退回需求", description = "2→1, 只有提交人, 理由必填 (DEMAND-1007); 通知受理人")
    public ApiResult<DemandView> returnDemand(@RequestBody DemandReasonRequest req) {
        return ApiResult.ok(writeService.returnDemand(req));
    }

    @RequiresPoint(DemandConstants.USE_POINT)
    @PostMapping("/verify")
    @Operation(summary = "验收通过", description = "2→3 (终态), 只有提交人; 四维评分 1~5 必填 (DEMAND-1006), "
            + "综合分落库; 通知受理人")
    public ApiResult<DemandView> verify(@RequestBody DemandVerifyRequest req) {
        return ApiResult.ok(writeService.verify(req));
    }

    @RequiresPoint(DemandConstants.USE_POINT)
    @PostMapping("/comment")
    @Operation(summary = "新留言", description = "只有提交人/受理人, 终态拒 DEMAND-1010; 内容必填 ≤1000 "
            + "(DEMAND-1013); append-only, 通知对方")
    public ApiResult<DemandView> comment(@RequestBody DemandCommentRequest req) {
        return ApiResult.ok(writeService.comment(req));
    }

    @RequiresPoint(DemandConstants.MANAGE_POINT)
    @PostMapping("/reassign")
    @Operation(summary = "改派受理人", description = "只有待受理期 (0), 受理后锁定 (DEMAND-1002); 新受理人"
            + "须存在且启用 (DEMAND-1009); 流水 admin 代操作, 通知新受理人")
    public ApiResult<DemandView> reassign(@RequestBody DemandReassignRequest req) {
        return ApiResult.ok(writeService.reassign(req));
    }

    @RequiresPoint(DemandConstants.MANAGE_POINT)
    @PostMapping("/force-finish")
    @Operation(summary = "强制完成", description = "2→3, 理由必填 (DEMAND-1007); 不代填评价 (评分列全空); "
            + "通知提交人")
    public ApiResult<DemandView> forceFinish(@RequestBody DemandReasonRequest req) {
        return ApiResult.ok(writeService.forceFinish(req));
    }

    @RequiresPoint(DemandConstants.MANAGE_POINT)
    @PostMapping("/proxy-create")
    @Operation(summary = "代录需求", description = "admin 指定提交人与受理人 (均须存在且启用), proxy=true; "
            + "走同一状态机 (仍待受理后受理), 流水 admin 代操作")
    public ApiResult<DemandView> proxyCreate(@RequestBody DemandProxyCreateRequest req) {
        return ApiResult.ok(writeService.proxyCreate(req));
    }

    @RequiresPoint(DemandConstants.MANAGE_POINT)
    @PostMapping("/export")
    @Operation(summary = "导出需求明细 xlsx", description = "二进制直出 (不走 envelope), 文件名随 month; "
            + "month=yyyy-MM 按提交月筛 (空 = 整表), 不含留言原文; 前端 fetch+blob 落盘")
    public ResponseEntity<Resource> export(@RequestParam(required = false) String month) {
        DemandExportService.ExportFile file = exportService.export(month);
        return DownloadSupport.attachment(file.bytes(), file.fileName(),
                MediaType.APPLICATION_OCTET_STREAM);
    }
}