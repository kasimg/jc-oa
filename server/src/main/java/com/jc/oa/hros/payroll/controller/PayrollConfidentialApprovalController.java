package com.jc.oa.hros.payroll.controller;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.service.PayrollApprovalWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 薪酬审批发起写端点 (刀9b V159): POST /api/payroll/pay-batch/submit (发放批 1→2, type 103);
 * 通过/驳回由 PayrollApprovalWriteBackNotifier 同事务回写。调薪审批发起端点随设置开关退役
 * (V272, 档案调薪恒直落), 100/101 回写监听仍保留给历史在途单。
 */
@Tag(name = "薪酬-审批发起", description = "发放批提交审批 (V159)")
@RestController
@RequestMapping("/api/payroll-confidential")
@RequiredArgsConstructor
public class PayrollConfidentialApprovalController {

    private final PayrollApprovalWriteService approvalWriteService;

    @RequiresPoint(PayrollConfidentialConstants.CONF_PAY_EDIT_POINT)
    @PostMapping("/pay-batch/submit")
    @Operation(summary = "发放批提交审批", description = "1 待发放 → 2 审批中 (直发口被状态闸挡); "
            + "建 103 薪资发放单 (ext 携批 id, 金额 = 批实发合计); 审批通过批置已发放写实发日期, "
            + "驳回置 4 审批拒绝 (可删可重建)")
    public ApiResult<Long> submitPay(@Valid @RequestBody PayrollIdRequest req) {
        return ApiResult.ok(approvalWriteService.submitPay(req));
    }
}
