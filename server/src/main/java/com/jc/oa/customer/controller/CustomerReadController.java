package com.jc.oa.customer.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.customer.dto.ContractTabsReadResult;
import com.jc.oa.customer.dto.CustomerContractsReadResult;
import com.jc.oa.customer.dto.CustomerTabsReadResult;
import com.jc.oa.customer.dto.CustomersReadResult;
import com.jc.oa.customer.service.ContractQueryService;
import com.jc.oa.customer.service.CustomerQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 客户域读端点 (B2 样板批, bootstrap 退役): GET /api/customers、GET /api/customerTabs、GET /api/contracts ——
 * 键名 = readKey = 现 policy 键, 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns};
 * 数据源与 {@link CustomerQueryService} 同一 QueryService (B1a 两口一源先例, B9b 聚合退役后为唯一读轨),
 * 行裁/fieldAcl 语义与聚合同链零漂移 (ReadGateParityTest)。
 *
 * <p>customers 行走列表行包 {@code CustomerRowView} (Q-6 行/详情拆分); contracts 现阶段
 * 直发详情 View —— 弹窗整单覆盖吃满 16 键 + 台账 at 排序, 行包无可砍 (契约 §1)。</p>
 *
 * <p><b>钦定样板 (仓根模板映射表引用)</b>: 读端点 controller 形状照此 —— {@code GET /api/<readKey>} +
 * {@code gate.page(readKey, query.rows(), roles.current(), Shell::new)} + 壳 record 挂
 * {@code @JsonFilter}+{@code @PolicyKey}; service 只产行集, 壳由 ReadGate 现场装配。</p>
 */
@Tag(name = "客户域", description = "客户档案/客户合同 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class CustomerReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final CustomerQueryService customerQueryService;
    private final ContractQueryService contractQueryService;

    @GetMapping("/customers")
    @Operation(summary = "客户档案行集",
            description = "serverFiltered 同源收口: 持 customer.tab.all 返回全量, 仅持 customer.tab.biz 返回本人商务客户, "
                    + "两签均无返回空集; supplier 由 denyBases 整键不发; fieldAcl 序列化期 hide/mask 照常生效")
    public ApiResult<CustomersReadResult> customers() {
        return ApiResult.ok(gate.page(BootstrapKeys.CUSTOMERS,
                customerQueryService.listRowsForCurrent(), roles.current(), CustomersReadResult::new));
    }

    @GetMapping("/customerTabs")
    @Operation(summary = "客户页签行集",
            description = "tab=biz|all: 服务内判点 (act:customer.tab.<tab>, 无点 CUS-0020; "
                    + "非法/缺 tab CUS-0019) + 按签裁行 (CustomerRowView 同 /api/customers); "
                    + "hiddenColumns 沿用 customers 口径")
    public ApiResult<CustomerTabsReadResult> customerTabs(@RequestParam(required = false) String tab) {
        return ApiResult.ok(gate.page(BootstrapKeys.CUSTOMER_TABS,
                customerQueryService.tabRows(tab), roles.current(), CustomerTabsReadResult::new));
    }

    @GetMapping("/contracts")
    @Operation(summary = "客户合同行集",
            description = "ReadGate 过闸 (serverFiltered: 按 act:contract.tab.* 与分签读口同源收口); 行 View 与写端点回读同形")
    public ApiResult<CustomerContractsReadResult> contracts() {
        return ApiResult.ok(gate.page(CustomerConstants.KEY_CONTRACTS,
                contractQueryService.scopedRows(), roles.current(), CustomerContractsReadResult::new));
    }

    @GetMapping("/contractTabs")
    @Operation(summary = "客户合同页签行集",
            description = "tab=owner|all: 服务内判点 (act:contract.tab.<tab>, 无点 CUS-0022; "
                    + "非法/缺 tab CUS-0021) + 按签裁行 (ContractView 同 /api/contracts); ReadGate 过闸, "
                    + "hiddenColumns 沿用 contracts 口径")
    public ApiResult<ContractTabsReadResult> contractTabs(@RequestParam(required = false) String tab) {
        return ApiResult.ok(gate.page(CustomerConstants.KEY_CONTRACT_TABS,
                contractQueryService.tabRows(tab), roles.current(), ContractTabsReadResult::new));
    }
}
