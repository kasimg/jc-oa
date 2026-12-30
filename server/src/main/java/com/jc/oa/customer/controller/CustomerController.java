package com.jc.oa.customer.controller;

import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.customer.dto.CustomerDeleteApplyRequest;
import com.jc.oa.customer.dto.CustomerDeleteApplyResult;
import com.jc.oa.customer.dto.CustomerView;
import com.jc.oa.customer.dto.CustomerSaveRequest;
import com.jc.oa.customer.dto.CustomerStatusRequest;
import com.jc.oa.customer.service.CustomerDeleteWriteService;
import com.jc.oa.customer.service.CustomerWriteService;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 客户域写端点 (契约 §2) —— 动作式 POST /api/customer/&lt;action&gt;, 动作名 = 前端
 * src/data/customers.ts 同名函数 (saveCustomer / setCustomerStatus)。
 * 抓包零写样本, 本类形状属本仓自定义; HTTP 恒 200, 业务失败走 envelope code。
 *
 * <p>返回行 ApiResult&lt;CustomerView&gt; 直返, 脱敏走新链 (PR4-4.3): CustomerView 挂 @JsonFilter+
 * @PolicyKey("customers"), 脱敏角色 (非商务线基线) 回读的行真名已换代号, 不因写一次而白捡全字段
 * (MaskParityTest 钉; 原派生键 ar/projects 2026-11-07 Q13 删除)。</p>
 */
@Tag(name = "客户管理", description = "客户主档与开票信息")
@RestController
@RequestMapping("/api/customer")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerWriteService writeService;
    private final CustomerDeleteWriteService deleteWriteService;

    @RequiresPoint(CustomerConstants.CUSTOMER_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑客户", description = "id 缺省即新增; 开票子表整单覆盖; 主档逐字段留痕")
    public ApiResult<CustomerView> save(@Valid @RequestBody CustomerSaveRequest req) {
        // 脱敏收窄由 CustomerView 的 @JsonFilter 序列化期按 fieldAcl[customers] 判定 (平价 MaskParityTest)
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(CustomerConstants.CUSTOMER_EDIT_POINT)
    @PostMapping("/status")
    @Operation(summary = "停用/启用客户", description = "BR-CUS-4 仅停启用无删除口, 不级联已挂项目与 AR")
    public ApiResult<CustomerView> status(@Valid @RequestBody CustomerStatusRequest req) {
        return ApiResult.ok(writeService.setStatus(req.id(), req.status()));
    }

    @RequiresPoint(CustomerConstants.CUSTOMER_DELETE_POINT)
    @PostMapping("/delete-apply")
    @Operation(summary = "申请删除客户",
            description = "前置: 客户已停用 + 无未完结引用 + 无在途删除申请; 生成统一审批表单 2130, "
                    + "在途期间主档与子表全锁, 商务总监审批通过后逻辑删")
    public ApiResult<CustomerDeleteApplyResult> deleteApply(
            @Valid @RequestBody CustomerDeleteApplyRequest req) {
        return ApiResult.ok(deleteWriteService.applyDelete(req));
    }
}
