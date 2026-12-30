package com.jc.oa.report.controller;

import com.jc.oa.common.web.ApiResult;
import com.jc.oa.report.dto.ReceiverCfgSaveRequest;
import com.jc.oa.report.dto.WorkReportRowView;
import com.jc.oa.report.dto.WorkReportSubmitRequest;
import com.jc.oa.report.service.WorkReportWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作汇报写端点: POST /api/work-report/&lt;action&gt;; HTTP 恒 200, 业务失败走 envelope
 * code (REPORT-1xxx)。
 *
 * <p>两端点<b>刻意不挂 @RequiresPoint</b> (进写闸 NO_GATE_PATHS + ArchUnit ALLOWLIST 双登记):
 * 2026-11-03 拍板「全员填报」, 端点只动会话人自己的行 (submit 永远落在会话人名下,
 * receiver-cfg 只存会话人自己的默认配置), admin 不免 —— 当事人业务闸是真闸,
 * 照任务中心先例同口径。</p>
 */
@Tag(name = "工作汇报-写", description = "提交 (首交/覆盖) / 保存默认汇报对象")
@RestController
@RequestMapping("/api/work-report")
@RequiredArgsConstructor
public class WorkReportWriteController {

    private final WorkReportWriteService writeService;

    @PostMapping("/submit")
    @Operation(summary = "提交工作汇报", description = "只能提交当前开放周期 (端点不收日期, "
            + "周期由服务端按当下时刻解析: 每日 <起点> – 次日 <起点>, 默认 09:30); "
            + "同周期重复提交 = 覆盖那份 (旧版进留痕表); 今日工作必填 (REPORT-1001), "
            + "汇报对象 ≥1 ≤50 且须在职启用 (REPORT-1003/1004/1005)")
    public ApiResult<WorkReportRowView> submit(@Valid @RequestBody WorkReportSubmitRequest req) {
        return ApiResult.ok(writeService.submit(req));
    }

    @PostMapping("/receiver-cfg")
    @Operation(summary = "保存默认汇报对象", description = "记住本次配置, 下次提交默认带出; "
            + "只存会话人自己的配置行")
    public ApiResult<Boolean> saveReceiverCfg(@Valid @RequestBody ReceiverCfgSaveRequest req) {
        writeService.saveReceiverCfg(req);
        return ApiResult.ok(Boolean.TRUE);
    }
}
