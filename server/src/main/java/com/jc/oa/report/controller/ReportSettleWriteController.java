package com.jc.oa.report.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.dto.ReportSettleAdjustRequest;
import com.jc.oa.report.dto.ReportSettleConfirmRequest;
import com.jc.oa.report.dto.ReportSettleConfirmView;
import com.jc.oa.report.dto.ReportSettleMonthView;
import com.jc.oa.report.dto.ReportSettlePeriodRequest;
import com.jc.oa.report.service.ReportSettleWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 日报结算写端点 (整月一键流程): 重算 / 确认 / 取消确认 / 微调; 业务判断全在写服务与规则闸。
 */
@Tag(name = "日报结算", description = "人事端日报结算 (重算/确认/取消/微调)")
@RestController
@RequestMapping("/api/work-report/settle")
@RequiredArgsConstructor
public class ReportSettleWriteController {

    private final ReportSettleWriteService writeService;

    @RequiresPoint(ReportConstants.POINT_SETTLE_RECALC)
    @PostMapping("/recalc")
    @Operation(summary = "重算", description = "已确认/未来月/早于起算月拒; 保留人事调整次数")
    public ApiResult<ReportSettleMonthView> recalc(
            @Valid @RequestBody ReportSettlePeriodRequest req) {
        return ApiResult.ok(writeService.recalc(req));
    }

    @RequiresPoint(ReportConstants.POINT_SETTLE_CONFIRM)
    @PostMapping("/confirm")
    @Operation(summary = "确认", description = "先兜底重算; 未判定窗口拒; 有变化/放假漏交先列名单再点一次")
    public ApiResult<ReportSettleConfirmView> confirm(
            @Valid @RequestBody ReportSettleConfirmRequest req) {
        return ApiResult.ok(writeService.confirm(req));
    }

    @RequiresPoint(ReportConstants.POINT_SETTLE_CONFIRM)
    @PostMapping("/cancel-confirm")
    @Operation(summary = "取消确认", description = "月度单已确认锁定拒; 回未确认后可重算/微调/再确认")
    public ApiResult<ReportSettleMonthView> cancelConfirm(
            @Valid @RequestBody ReportSettlePeriodRequest req) {
        return ApiResult.ok(writeService.cancelConfirm(req));
    }

    @RequiresPoint(ReportConstants.POINT_SETTLE_ADJUST)
    @PostMapping("/adjust")
    @Operation(summary = "微调", description = "迟交/漏交加减次数 + 原因必填; 每次留痕, 重算不冲")
    public ApiResult<ReportSettleMonthView> adjust(
            @Valid @RequestBody ReportSettleAdjustRequest req) {
        return ApiResult.ok(writeService.adjust(req));
    }
}