package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseInternalSettleDeleteLineRequest;
import com.jc.oa.baseoperating.dto.BaseInternalSettleSaveLineRequest;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping.InternalSettleDetailView;
import com.jc.oa.baseoperating.service.BaseOperatingInternalSettleWriteService;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地内部结算明细写端点（首行自动建单、追加/更正/软删除同事务更新总额与留痕）。
 */
@Tag(name = "基地经营-内部结算写", description = "内部结算明细保存（自动建单/追加/更正）/ 软删除")
@RestController
@RequestMapping("/api/base-operating/internal-settlement")
@RequiredArgsConstructor
public class BaseOperatingInternalSettleWriteController {

    private final BaseOperatingInternalSettleWriteService writeService;

    @PostMapping("/line/save")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_PROJECT_PRICE,
        BaseOperatingConstants.POINT_PROJECT_PARTY,
        BaseOperatingConstants.POINT_SETTLE_APPLY,
        BaseOperatingConstants.POINT_SETTLE_BIZ_APPROVE
    })
    @Operation(summary = "保存内部结算明细", description = "首行自动创建项目×基地×自然月唯一月单，编辑明细必填原因")
    public ApiResult<InternalSettleDetailView> saveLine(
            @Valid @RequestBody BaseInternalSettleSaveLineRequest req) {
        return ApiResult.ok(writeService.saveLine(req));
    }

    @PostMapping("/line/delete")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_PROJECT_PRICE,
        BaseOperatingConstants.POINT_PROJECT_PARTY,
        BaseOperatingConstants.POINT_SETTLE_APPLY,
        BaseOperatingConstants.POINT_SETTLE_BIZ_APPROVE
    })
    @Operation(summary = "软删除内部结算明细", description = "必填删除原因，删除末行保留月单与历史留痕")
    public ApiResult<InternalSettleDetailView> deleteLine(
            @Valid @RequestBody BaseInternalSettleDeleteLineRequest req) {
        return ApiResult.ok(writeService.deleteLine(req));
    }
}
