package com.jc.oa.reim.controller;

import com.jc.oa.reim.ReimConstants;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.reim.dto.ReimAttributionRequest;
import com.jc.oa.reim.dto.ReimAttributionView;
import com.jc.oa.reim.dto.ReimPaidView;
import com.jc.oa.reim.dto.ReimMarkPaidRequest;
import com.jc.oa.reim.service.ReimAttributionWriteService;
import com.jc.oa.reim.service.ReimPayService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 报销域写端点 (契约 §2) —— 刀3 迁审批引擎后仅存 /mark-paid (AP 付款动作, 不在迁移范围):
 * 发起与审批走引擎链 (自定义型 2100, 回写 reim 镜像, ReimWritebackHandler),
 * 原 launch/finance-approve/finance-patch/gm-approve/reject/resubmit 六写端点随切片②退役。
 * HTTP 恒 200, 业务失败走 envelope code; /mark-paid data = {updated: n} (批量例外)。
 * 操作人一律会话昵称 (A4), 请求体不含 who。
 */
@Tag(name = "报销管理", description = "AP 支付标记 (发起/审批走审批引擎链)")
@RestController
@RequestMapping("/api/reim")
@RequiredArgsConstructor
public class ReimController {

    private final ReimPayService payService;
    private final ReimAttributionWriteService attributionService;

    @RequiresPoint(ReimConstants.PAY_POINT)
    @PostMapping("/mark-paid")
    public ApiResult<ReimPaidView> markPaid(@RequestBody ReimMarkPaidRequest req) {
        return ApiResult.ok(payService.markPaid(req));
    }

    @RequiresPoint(ReimConstants.FINANCE_POINT)
    @PostMapping("/attribution-month")
    public ApiResult<ReimAttributionView> attributionMonth(@RequestBody ReimAttributionRequest req) {
        return ApiResult.ok(attributionService.setMonth(req));
    }
}
