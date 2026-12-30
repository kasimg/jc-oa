package com.jc.oa.report.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.dto.WorkReportAdminReadResult;
import com.jc.oa.report.service.WorkReportAdminQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作汇报管理面读端点 (白名单): 复用读键 report 过 ReadGate 出壳;
 * 管理点闸 (act:report.whitelist, admin 恒通) 在 Validator 内做。
 */
@Tag(name = "工作汇报-管理", description = "白名单列表/候选 (读)")
@RestController
@RequestMapping("/api/work-report")
@RequiredArgsConstructor
public class WorkReportAdminReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final WorkReportAdminQueryService query;

    @GetMapping("/whitelist")
    @Operation(summary = "白名单列表", description = "需 act:report.whitelist (admin 恒通); 最近加入在前")
    public ApiResult<WorkReportAdminReadResult> whitelist() {
        return ApiResult.ok(gate.page(ReportConstants.READ_KEY, query.whitelistRows(),
                roles.current(), WorkReportAdminReadResult::new));
    }

    @GetMapping("/whitelist-candidates")
    @Operation(summary = "白名单候选员工", description = "需 act:report.whitelist; 在职员工关键字搜索 (已入白名单排除)")
    public ApiResult<WorkReportAdminReadResult> whitelistCandidates(
            @RequestParam(required = false) String keyword) {
        return ApiResult.ok(gate.page(ReportConstants.READ_KEY, query.whitelistCandidates(keyword),
                roles.current(), WorkReportAdminReadResult::new));
    }
}