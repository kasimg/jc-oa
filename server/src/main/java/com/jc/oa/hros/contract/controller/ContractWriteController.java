package com.jc.oa.hros.contract.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.contract.ContractConstants;
import com.jc.oa.hros.contract.dto.ContractBatchEndRequest;
import com.jc.oa.hros.contract.dto.ContractBatchFinalizeRequest;
import com.jc.oa.hros.contract.dto.ContractBatchResultView;
import com.jc.oa.hros.contract.dto.ContractChangeTypeRequest;
import com.jc.oa.hros.contract.dto.ContractEndRequest;
import com.jc.oa.hros.contract.dto.ContractFinalizeRequest;
import com.jc.oa.hros.contract.dto.ContractRenewRequest;
import com.jc.oa.hros.contract.dto.ContractRowView;
import com.jc.oa.hros.contract.dto.ContractSignRequest;
import com.jc.oa.hros.contract.service.PersonnelContractWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 合同管理族写端点: 签订 / 批量续签 / 办结 (单+批) / 解除 (单+批) / 终止 (单+批) / 调整类型。
 * 批量一律逐条独立事务容错 (成功计数 + 失败明细), 失败行不影响其它行。
 */
@Tag(name = "人事-合同-写", description = "签订、续签、办结、解除、终止、调整类型")
@RestController
@RequestMapping("/api/personnel/contract")
@RequiredArgsConstructor
public class ContractWriteController {

    private final PersonnelContractWriteService writeService;

    @RequiresPoint(ContractConstants.EDIT_POINT)
    @PostMapping("/sign")
    @Operation(summary = "签订合同", description = "同员工 + 同类型重签时签署序号 +1; 合同编号唯一")
    public ApiResult<ContractRowView> sign(@Valid @RequestBody ContractSignRequest req) {
        return ApiResult.ok(writeService.sign(req));
    }

    @RequiresPoint(ContractConstants.EDIT_POINT)
    @PostMapping("/renew")
    @Operation(summary = "批量续签", description = "keepContinue=1 从原合同结束日次日接续, 否则用签署日; 逐条容错")
    public ApiResult<ContractBatchResultView> renew(@Valid @RequestBody ContractRenewRequest req) {
        return ApiResult.ok(writeService.renew(req));
    }

    @RequiresPoint(ContractConstants.EDIT_POINT)
    @PostMapping("/finalize")
    @Operation(summary = "办结", description = "仅执行中/未执行可办结; 只记办结日期")
    public ApiResult<ContractRowView> finalize(@Valid @RequestBody ContractFinalizeRequest req) {
        return ApiResult.ok(writeService.finalize(req));
    }

    @RequiresPoint(ContractConstants.EDIT_POINT)
    @PostMapping("/batch-finalize")
    @Operation(summary = "批量办结", description = "逐条容错")
    public ApiResult<ContractBatchResultView> batchFinalize(
            @Valid @RequestBody ContractBatchFinalizeRequest req) {
        return ApiResult.ok(writeService.batchFinalize(req));
    }

    @RequiresPoint(ContractConstants.EDIT_POINT)
    @PostMapping("/remove")
    @Operation(summary = "解除合同", description = "解除日期须落在合同期间内; 状态 → 已解除")
    public ApiResult<ContractRowView> remove(@Valid @RequestBody ContractEndRequest req) {
        return ApiResult.ok(writeService.remove(req));
    }

    @RequiresPoint(ContractConstants.EDIT_POINT)
    @PostMapping("/batch-remove")
    @Operation(summary = "批量解除", description = "逐条容错")
    public ApiResult<ContractBatchResultView> batchRemove(
            @Valid @RequestBody ContractBatchEndRequest req) {
        return ApiResult.ok(writeService.batchRemove(req));
    }

    @RequiresPoint(ContractConstants.EDIT_POINT)
    @PostMapping("/terminate")
    @Operation(summary = "终止合同", description = "终止日期须落在合同期间内; 状态 → 已终止")
    public ApiResult<ContractRowView> terminate(@Valid @RequestBody ContractEndRequest req) {
        return ApiResult.ok(writeService.terminate(req));
    }

    @RequiresPoint(ContractConstants.EDIT_POINT)
    @PostMapping("/batch-terminate")
    @Operation(summary = "批量终止", description = "逐条容错")
    public ApiResult<ContractBatchResultView> batchTerminate(
            @Valid @RequestBody ContractBatchEndRequest req) {
        return ApiResult.ok(writeService.batchTerminate(req));
    }

    @RequiresPoint(ContractConstants.EDIT_POINT)
    @PostMapping("/change-type")
    @Operation(summary = "调整合同类型", description = "仅执行中/未执行; 新类型须启用且适配员工用工类型")
    public ApiResult<ContractRowView> changeType(
            @Valid @RequestBody ContractChangeTypeRequest req) {
        return ApiResult.ok(writeService.changeType(req));
    }
}
