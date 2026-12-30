package com.jc.oa.hros.payroll.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollSelfSlipFeedbackRequest;
import com.jc.oa.hros.payroll.dto.PayrollSelfSlipsReadResult;
import com.jc.oa.hros.payroll.service.PayrollQueryService;
import com.jc.oa.hros.payroll.service.PayrollSlipQueryService;
import com.jc.oa.hros.payroll.service.PayrollSlipSelfWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工资条自助端点 (原员工门户刀8 V157, 2026-11-05 并入主站员工中心): GET /api/payroll/self/slips (身份由会话反查) +
 * POST /self/slip/confirm|feedback (payroll.slip.self 自助点, 与管理面 payroll.slip.edit
 * 互不包含, 照考勤 V112 双轨纪律); 身份闸 SAL-1052 未绑定 / SAL-1091 非本人行。
 */
@Tag(name = "薪酬-我的工资条自助", description = "本人已发工资条读 + 确认/异议两自助动作 (刀8)")
@RestController
@RequestMapping("/api/payroll")
@RequiredArgsConstructor
public class PayrollSlipSelfController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PayrollQueryService queryService;
    private final PayrollSlipQueryService slipQueryService;
    private final PayrollSlipSelfWriteService slipSelfWriteService;

    @GetMapping("/self/slips")
    @Operation(summary = "我的工资条列表", description = "身份由会话反查 (禁前端传他人 id, 结构上不吃任何参数); "
            + "仅已发送批的本人行, 年月倒序, 每行含逐列快照与三金额 + 确认状态; 无已发送行返回空列表; "
            + "账号未绑定员工档案 SAL-1052")
    public ApiResult<PayrollSelfSlipsReadResult> selfSlips() {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_SELF_SLIPS,
                slipQueryService.selfSlips(queryService.selfEmployeeId()),
                roles.current(), PayrollSelfSlipsReadResult::new));
    }

    @RequiresPoint(PayrollConstants.SLIP_SELF_POINT)
    @PostMapping("/self/slip/confirm")
    @Operation(summary = "确认工资条", description = "本人行 0 未确认/2 有异议 → 1 已确认 (写确认时间); "
            + "已确认再确认幂等成功; 未发送批的行/非本人行/查无 SAL-1091")
    public ApiResult<Void> confirm(@Valid @RequestBody PayrollIdRequest req) {
        slipSelfWriteService.confirm(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(PayrollConstants.SLIP_SELF_POINT)
    @PostMapping("/self/slip/feedback")
    @Operation(summary = "提交异议", description = "本人行任意确认态 → 2 有异议 (写异议内容与时间); "
            + "内容非空 SAL-1092; 未发送批的行/非本人行/查无 SAL-1091")
    public ApiResult<Void> feedback(@Valid @RequestBody PayrollSelfSlipFeedbackRequest req) {
        slipSelfWriteService.feedback(req);
        return ApiResult.ok(null);
    }
}
