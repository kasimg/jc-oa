package com.jc.oa.hros.contract.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.contract.EcontractConstants;
import com.jc.oa.hros.contract.dto.EcontractIdRequest;
import com.jc.oa.hros.contract.dto.EcontractSaveRequest;
import com.jc.oa.hros.contract.dto.EcontractView;
import com.jc.oa.hros.contract.service.EcontractWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 电子合同写端点 (台账桩): POST /api/econtract/contract/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (CON-1xxx)。
 * 〔台账桩刻意不做〕外部电子签署、续签与入转调离联动 —— 只留登记/编辑/解除三口。
 */
@Tag(name = "电子合同-登记", description = "合同登记/编辑、解除 (台账桩)")
@RestController
@RequestMapping("/api/econtract/contract")
@RequiredArgsConstructor
public class EcontractWriteController {

    private final EcontractWriteService writeService;

    @RequiresPoint(EcontractConstants.EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "登记/编辑合同", description = "id 空 = 登记 (恒履行中); 编号未删行内唯一 (CON-1002); "
            + "员工存在 CON-1005; 类型/期限枚举闸 CON-1003/1004; 固定期限必填到期日、无固定期限禁带 "
            + "CON-1008/1009; 到期不早于起始 CON-1007; 已解除终态拒改 CON-1011")
    public ApiResult<EcontractView> save(@Valid @RequestBody EcontractSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(EcontractConstants.EDIT_POINT)
    @PostMapping("/terminate")
    @Operation(summary = "解除合同", description = "履行中 → 已解除 (终态, 不可再编辑/重复解除 CON-1011); "
            + "查无 CON-1001; 已到期展示态行同样可解除 (台账桩: 到期不落库)")
    public ApiResult<EcontractView> terminate(@Valid @RequestBody EcontractIdRequest req) {
        return ApiResult.ok(writeService.terminate(req));
    }
}
