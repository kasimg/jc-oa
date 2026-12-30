package com.jc.oa.report.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.dto.WorkReportWhitelistAddRequest;
import com.jc.oa.report.dto.WorkReportWhitelistRemoveRequest;
import com.jc.oa.report.service.WorkReportAdminWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作汇报管理面写端点: 白名单加入/移出。
 * 静态写闸走 @RequiresPoint (report.whitelist, admin 基线恒通);
 * 业务例外判定在 WorkReportAdminValidator (service 层统一折 REPORT-1xxx 信封)。
 */
@Tag(name = "工作汇报-管理", description = "白名单维护 (写)")
@RestController
@RequestMapping("/api/work-report")
@RequiredArgsConstructor
public class WorkReportAdminWriteController {

    private final WorkReportAdminWriteService writeService;

    @RequiresPoint(ReportConstants.POINT_WHITELIST)
    @PostMapping("/whitelist/add")
    @Operation(summary = "加入白名单", description = "需 report.whitelist; 员工须在职, 重复加入 REPORT-1024")
    public ApiResult<Boolean> addWhitelist(@Valid @RequestBody WorkReportWhitelistAddRequest req) {
        writeService.addWhitelist(req);
        return ApiResult.ok(Boolean.TRUE);
    }

    @RequiresPoint(ReportConstants.POINT_WHITELIST)
    @PostMapping("/whitelist/remove")
    @Operation(summary = "移出白名单", description = "需 report.whitelist; 逻辑删并留移出操作人/时刻")
    public ApiResult<Boolean> removeWhitelist(@Valid @RequestBody WorkReportWhitelistRemoveRequest req) {
        writeService.removeWhitelist(req);
        return ApiResult.ok(Boolean.TRUE);
    }
}