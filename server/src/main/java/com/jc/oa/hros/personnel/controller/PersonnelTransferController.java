package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.BatchIdsRequest;
import com.jc.oa.hros.personnel.dto.FlowBatchResultView;
import com.jc.oa.hros.personnel.dto.PersonnelIdRequest;
import com.jc.oa.hros.personnel.dto.TransferApplyRequest;
import com.jc.oa.hros.personnel.dto.TransferCancelRequest;
import com.jc.oa.hros.personnel.dto.TransferView;
import com.jc.oa.hros.personnel.service.PersonnelTransferWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 异动单写端点: 发起 / 确认 / 撤销 / 批量删除;
 * HTTP 恒 200, 业务失败走 envelope code (PER-1xxx)。
 */
@Tag(name = "人事-异动", description = "任职部门/岗位变更单")
@RestController
@RequestMapping("/api/personnel/transfer")
@RequiredArgsConstructor
public class PersonnelTransferController {

    private final PersonnelTransferWriteService writeService;

    @RequiresPoint(PersonnelConstants.TRANSFER_EDIT_POINT)
    @PostMapping("/apply")
    @Operation(summary = "发起异动", description = "调岗/晋升/降级三型; 在途唯一 (对齐原站 transfer_running)")
    public ApiResult<TransferView> apply(@Valid @RequestBody TransferApplyRequest req) {
        return ApiResult.ok(writeService.apply(req));
    }

    @RequiresPoint(PersonnelConstants.TRANSFER_EDIT_POINT)
    @PostMapping("/confirm")
    @Operation(summary = "确认异动生效", description = "新部门/岗位写回主档, 单据置已生效; "
            + "任职段收口旧段并开新段 (一期不做生效日调度, confirm 即落)")
    public ApiResult<TransferView> confirm(@Valid @RequestBody PersonnelIdRequest req) {
        return ApiResult.ok(writeService.confirm(req));
    }

    @RequiresPoint(PersonnelConstants.TRANSFER_EDIT_POINT)
    @PostMapping("/cancel")
    @Operation(summary = "撤销异动", description = "待生效单 → 已撤销 (重复撤销幂等); "
            + "已生效单不可撤 (PER-1049)")
    public ApiResult<TransferView> cancel(@Valid @RequestBody TransferCancelRequest req) {
        return ApiResult.ok(writeService.cancel(req));
    }

    @RequiresPoint(PersonnelConstants.TRANSFER_EDIT_POINT)
    @PostMapping("/batch-delete")
    @Operation(summary = "批量删除异动单", description = "已生效单也可删 (对齐原站 batch delete)")
    public ApiResult<FlowBatchResultView> batchDelete(@Valid @RequestBody BatchIdsRequest req) {
        return ApiResult.ok(writeService.batchDelete(req));
    }
}
