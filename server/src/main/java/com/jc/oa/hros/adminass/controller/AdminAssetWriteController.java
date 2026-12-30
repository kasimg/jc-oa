package com.jc.oa.hros.adminass.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.adminass.AdminAssetConstants;
import com.jc.oa.hros.adminass.dto.AdminAssetIdRequest;
import com.jc.oa.hros.adminass.dto.AdminAssetReceiveRequest;
import com.jc.oa.hros.adminass.dto.AdminAssetSaveRequest;
import com.jc.oa.hros.adminass.dto.AdminAssetView;
import com.jc.oa.hros.adminass.service.AdminAssetWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 行政管理写端点 (台账桩): POST /api/adminasset/asset/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (ADM-1xxx)。
 * 〔台账桩刻意不做〕采购入库、盘点、维修工单、与审批流联动 —— 只留登记/编辑 + 报废/领用/归还。
 */
@Tag(name = "行政管理-登记", description = "资产登记/编辑、报废/领用/归还 (台账桩)")
@RestController
@RequestMapping("/api/adminasset/asset")
@RequiredArgsConstructor
public class AdminAssetWriteController {

    private final AdminAssetWriteService writeService;

    @RequiresPoint(AdminAssetConstants.EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "登记/编辑资产", description = "id 空 = 登记 (走库默认闲置无领用人, status 不经本口); "
            + "编号未删行内唯一 (ADM-1002); 类别枚举 ADM-1003; 报废终态拒改 ADM-1006")
    public ApiResult<AdminAssetView> save(@Valid @RequestBody AdminAssetSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(AdminAssetConstants.EDIT_POINT)
    @PostMapping("/scrap")
    @Operation(summary = "报废", description = "在用/闲置 → 报废 (终态, 清领用人; 重复报废拒 ADM-1006); "
            + "查无 ADM-1001")
    public ApiResult<AdminAssetView> scrap(@Valid @RequestBody AdminAssetIdRequest req) {
        return ApiResult.ok(writeService.scrap(req));
    }

    @RequiresPoint(AdminAssetConstants.EDIT_POINT)
    @PostMapping("/receive")
    @Operation(summary = "领用", description = "闲置 → 在用 + 挂领用员工 (非闲置前置拒 ADM-1005, "
            + "报废终态拒 ADM-1006); 员工必传 ADM-1007、存在 ADM-1004; 查无 ADM-1001")
    public ApiResult<AdminAssetView> receive(@Valid @RequestBody AdminAssetReceiveRequest req) {
        return ApiResult.ok(writeService.receive(req));
    }

    @RequiresPoint(AdminAssetConstants.EDIT_POINT)
    @PostMapping("/return")
    @Operation(summary = "归还", description = "在用 → 闲置 + 清领用人 (非在用前置拒 ADM-1005, "
            + "报废终态拒 ADM-1006); 查无 ADM-1001")
    public ApiResult<AdminAssetView> returnAsset(@Valid @RequestBody AdminAssetIdRequest req) {
        return ApiResult.ok(writeService.returnAsset(req));
    }
}
