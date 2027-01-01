package com.jc.oa.report.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.ReportErrorCode;
import com.jc.oa.report.dto.ReportSettleReadResult;
import com.jc.oa.report.service.ReportSettleQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 日报结算读端点: GET /api/report-settle?year=&amp;month=&amp;groupId= —— 键名 = policy 键 reportSettle,
 * 经 {@link ReadGate} 过闸出壳; 查看功能点闸在 QueryService (report.settle.view); 按考勤组×周期独立.
 */
@Tag(name = "日报结算", description = "人事端日报结算月视图 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReportSettleReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final ReportSettleQueryService query;

    @GetMapping("/report-settle")
    @Operation(summary = "日报结算月视图", description = "year/month/groupId 必填; 按考勤组独立, "
            + "保密区排班制组按 21~20 周期口径; 一人一行含迟交/漏交 tip 数据")
    public ApiResult<ReportSettleReadResult> month(@RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) String groupId) {
        if (year == null || month == null) {
            throw ReportErrorCode.FILTER_BAD.of();
        }
        return ApiResult.ok(gate.page(ReportConstants.READ_KEY_SETTLE,
                List.of(query.monthView(year, month, groupId)), roles.current(),
                ReportSettleReadResult::new));
    }
}