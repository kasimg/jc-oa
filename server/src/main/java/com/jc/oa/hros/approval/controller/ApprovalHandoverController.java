package com.jc.oa.hros.approval.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.dto.ApprovalHandoverRequest;
import com.jc.oa.hros.approval.service.ApprovalHandoverWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审批交接写端点 (V158, 原站 abnormal/flow 形态): POST /api/approval/handover ——
 * from 名下在途未处理审批行 + 审批中单据指针整体移交 to; 回实际换人行数。
 */
@Tag(name = "审批-交接", description = "在途单据整体移交 (流程交接)")
@RestController
@RequestMapping("/api/approval")
@RequiredArgsConstructor
public class ApprovalHandoverController {

    private final ApprovalHandoverWriteService handoverWriteService;

    @RequiresPoint(ApprovalConstants.HANDOVER_POINT)
    @PostMapping("/handover")
    @Operation(summary = "流程交接", description = "from 的全部未处理审批行 (含未来节点) 换为 to, "
            + "审批中单据当前指针同步; 接收人收一条汇总站内信; 双方同一人/目标不合法 APR-1087; "
            + "回实际换人行数 (0 = 无在途单)")
    public ApiResult<Integer> handover(@Valid @RequestBody ApprovalHandoverRequest req) {
        return ApiResult.ok(handoverWriteService.handover(req));
    }
}
