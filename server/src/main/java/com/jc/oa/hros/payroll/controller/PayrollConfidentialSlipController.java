package com.jc.oa.hros.payroll.controller;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchCreateRequest;
import com.jc.oa.hros.payroll.service.PayrollSlipWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工资条写端点 (刀8 V157): POST /api/payroll/slip-batch/create|send|delete +
 * /slip-feedback/handle; HTTP 恒 200, 业务失败走 envelope code (SAL-1086~1091)。
 */
@Tag(name = "薪酬-电子工资条", description = "建批/发送(站内信)/删除 + 反馈标记已处理 (刀8)")
@RestController
@RequestMapping("/api/payroll-confidential")
@RequiredArgsConstructor
public class PayrollConfidentialSlipController {

    private final PayrollSlipWriteService slipWriteService;

    @RequiresPoint(PayrollConfidentialConstants.CONF_SLIP_EDIT_POINT)
    @PostMapping("/slip-batch/create")
    @Operation(summary = "创建工资条批", description = "从该月全部已确认月度单拷列值快照; "
            + "无已确认单 SAL-1087; 批名按月自动拟, 重名 SAL-1088; 建批后为未发送态 (行对门户不可见)")
    public ApiResult<Long> create(@Valid @RequestBody PayrollSlipBatchCreateRequest req) {
        return ApiResult.ok(slipWriteService.create(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_SLIP_EDIT_POINT)
    @PostMapping("/slip-batch/send")
    @Operation(summary = "发送工资条", description = "1 未发送 → 2 已发送 (写发送时间); 逐员工站内信 "
            + "(jump_url 指门户我的工资条, 未绑定账号桥的员工静默跳过); 回实际送达数; 其他状态拒 SAL-1089")
    public ApiResult<Integer> send(@Valid @RequestBody PayrollIdRequest req) {
        return ApiResult.ok(slipWriteService.send(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_SLIP_EDIT_POINT)
    @PostMapping("/slip-batch/delete")
    @Operation(summary = "删除工资条批", description = "仅未发送可删 (批行随删); 已发送拒 SAL-1090")
    public ApiResult<Void> delete(@Valid @RequestBody PayrollIdRequest req) {
        slipWriteService.delete(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_SLIP_EDIT_POINT)
    @PostMapping("/slip-feedback/handle")
    @Operation(summary = "反馈标记已处理", description = "仅异议行可标 (不改确认状态, 只落处理标记与时间); "
            + "非异议行/查无 SAL-1091")
    public ApiResult<Void> handleFeedback(@Valid @RequestBody PayrollIdRequest req) {
        slipWriteService.handleFeedback(req);
        return ApiResult.ok(null);
    }
}
