package com.jc.oa.supplier.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.supplier.dto.SuppliersReadResult;
import com.jc.oa.supplier.service.SupplierQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 供应商域读端点 (B8b, bootstrap 退役): GET /api/suppliers —— 键名 = readKey = 现 policy 键,
 * 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns}; 数据源与 {@link SupplierQueryService}
 * 同一 {@link SupplierQueryService} (B1a 两口一源先例, B9b 聚合退役后为唯一读轨)
 * scope=all readRoles=* 无行裁, 行 = {@code SupplierRowView} 详情 View 全量 (供应商主档自身,
 * 无跨域显示键零 Q-C 落点; 三金额格 HIDE money 为 B1b 存量登记, 聚合/写后整键/读端点三处同格)。
 */
@Tag(name = "供应商管理", description = "供应商档案聚合行集 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SupplierReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final SupplierQueryService queryService;

    @GetMapping("/suppliers")
    @Operation(summary = "供应商档案行集",
            description = "ReadGate 过闸 (scope=all 全量直发); 行 40 键详情 View 全量直发 "
                    + "(创建时间倒序 + id 倒序稳定, 批次6.5 裁决; 嵌套段 @JsonUnwrapped 摊平)")
    public ApiResult<SuppliersReadResult> suppliers() {
        return ApiResult.ok(gate.page(BootstrapKeys.SUPPLIERS,
                queryService.rows(), roles.current(), SuppliersReadResult::new));
    }
}
