package com.jc.oa.hros.payroll.controller;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchCreateRequest;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchExportView;
import com.jc.oa.hros.payroll.service.PayrollPayQueryService;
import com.jc.oa.hros.payroll.service.PayrollPayWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.jc.oa.hros.org.util.OrgIdUtils;

/**
 * 工资发放写端点 (刀6 V155): POST /api/payroll/pay-batch/create|pay|delete|export-bank;
 * HTTP 恒 200, 业务失败走 envelope code (SAL-1080~1083), 成功路径落操作记录。
 * 直发通道本刀开 (1 待发放 → 3 已发放); 审批通道 (1 → 2 审批中) 刀9 接发放审批型。
 */
@Tag(name = "薪酬-工资发放", description = "建批/直发/删除 + 银行代发 CSV 导出")
@RestController
@RequestMapping("/api/payroll-confidential")
@RequiredArgsConstructor
public class PayrollConfidentialPayController {

    private final PayrollPayWriteService payWriteService;
    private final PayrollPayQueryService payQueryService;

    @RequiresPoint(PayrollConfidentialConstants.CONF_PAY_EDIT_POINT)
    @PostMapping("/pay-batch/create")
    @Operation(summary = "创建发放批", description = "从该月已确认月度单拷列值快照 (employeeIds 空 = 全部); "
            + "无已确认单 SAL-1080; 批名按月自动拟, 重名 SAL-1083 (先删旧批); 快照口径不回写月度单")
    public ApiResult<Long> create(@Valid @RequestBody PayrollPayBatchCreateRequest req) {
        return ApiResult.ok(payWriteService.create(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_PAY_EDIT_POINT)
    @PostMapping("/pay-batch/pay")
    @Operation(summary = "确认发放 (直发)", description = "1 待发放 → 3 已发放 (写实发日期); "
            + "其他状态拒 SAL-1082; 审批通道刀9 接")
    public ApiResult<Void> pay(@Valid @RequestBody PayrollIdRequest req) {
        payWriteService.pay(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_PAY_EDIT_POINT)
    @PostMapping("/pay-batch/delete")
    @Operation(summary = "删除发放批", description = "1 待发放 / 4 审批拒绝可删 (批行随删); 其他状态拒 SAL-1082")
    public ApiResult<Void> delete(@Valid @RequestBody PayrollIdRequest req) {
        payWriteService.delete(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_PAY_EDIT_POINT)
    @PostMapping("/pay-batch/export-bank")
    @Operation(summary = "银行代发 CSV 导出", description = "列 = 员工/银行/卡号/实发/开户行; "
            + "员工卡缺失照出行并计数回显 (missingCardCount), 开户行缺失折空串")
    public ApiResult<PayrollPayBatchExportView> exportBank(@Valid @RequestBody PayrollIdRequest req) {
        return ApiResult.ok(payQueryService.exportBankCsv(
                OrgIdUtils.parseOrNull(req.id())));
    }
}
