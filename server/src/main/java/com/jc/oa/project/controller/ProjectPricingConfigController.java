package com.jc.oa.project.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ComboTemplateSaveRequest;
import com.jc.oa.project.dto.CustomerStageSaveRequest;
import com.jc.oa.project.dto.FactorSaveRequest;
import com.jc.oa.project.dto.PricingConfigDelRequest;
import com.jc.oa.project.dto.PricingConfigReadResult;
import com.jc.oa.project.dto.PricingConfigView;
import com.jc.oa.project.service.ProjectPricingConfigQueryService;
import com.jc.oa.project.service.ProjectPricingConfigWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 环节计价配置面端点 (客户环节字典 / 因子池 / 组合模板库): 读 GET /api/pricingConfig
 * (ReadGate 过闸, 壳 {rows,hiddenColumns}); 写动作式 POST /api/pricingConfig/&lt;action&gt;,
 * 权限点复用字典管理点 (ProjectConstants.DICT_POINT = dict)。
 */
@Tag(name = "环节计价配置", description = "客户环节字典 / 因子池 / 组合模板库")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ProjectPricingConfigController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final ProjectPricingConfigQueryService queryService;
    private final ProjectPricingConfigWriteService writeService;

    @GetMapping("/pricingConfig")
    @Operation(summary = "环节计价配置面聚合读", description = "ReadGate 过闸; rows = {customerStages,factors,templates}")
    public ApiResult<PricingConfigReadResult> pricingConfig() {
        return ApiResult.ok(gate.page(BootstrapKeys.PRICING_CONFIG,
                queryService.snapshot(), roles.current(), PricingConfigReadResult::new));
    }

    @RequiresPoint(ProjectConstants.DICT_POINT)
    @PostMapping("/pricingConfig/customerStageSave")
    @Operation(summary = "保存客户环节字典项", description = "id 空 = 新建; stages ⊆ acceptStage 字典值; 被引用后禁改 stages")
    public ApiResult<PricingConfigView> customerStageSave(@Valid @RequestBody CustomerStageSaveRequest req) {
        return ApiResult.ok(writeService.saveCustomerStage(req));
    }

    @RequiresPoint(ProjectConstants.DICT_POINT)
    @PostMapping("/pricingConfig/customerStageDel")
    @Operation(summary = "删除客户环节字典项", description = "被项目引用 → 结构锁拒")
    public ApiResult<PricingConfigView> customerStageDel(@Valid @RequestBody PricingConfigDelRequest req) {
        return ApiResult.ok(writeService.deleteCustomerStage(req));
    }

    @RequiresPoint(ProjectConstants.DICT_POINT)
    @PostMapping("/pricingConfig/factorSave")
    @Operation(summary = "保存因子池成员", description = "code 稳定标识不可改, dictType 须有值集")
    public ApiResult<PricingConfigView> factorSave(@Valid @RequestBody FactorSaveRequest req) {
        return ApiResult.ok(writeService.saveFactor(req));
    }

    @RequiresPoint(ProjectConstants.DICT_POINT)
    @PostMapping("/pricingConfig/factorDel")
    @Operation(summary = "删除因子池成员", description = "被组合模板引用 → 结构锁拒")
    public ApiResult<PricingConfigView> factorDel(@Valid @RequestBody PricingConfigDelRequest req) {
        return ApiResult.ok(writeService.deleteFactor(req));
    }

    @RequiresPoint(ProjectConstants.DICT_POINT)
    @PostMapping("/pricingConfig/templateSave")
    @Operation(summary = "保存组合模板", description = "factorCodes 引用因子池 code; 被项目引用后因子集锁改")
    public ApiResult<PricingConfigView> templateSave(@Valid @RequestBody ComboTemplateSaveRequest req) {
        return ApiResult.ok(writeService.saveComboTemplate(req));
    }

    @RequiresPoint(ProjectConstants.DICT_POINT)
    @PostMapping("/pricingConfig/templateDel")
    @Operation(summary = "删除组合模板", description = "被项目一级明细引用 → 结构锁拒")
    public ApiResult<PricingConfigView> templateDel(@Valid @RequestBody PricingConfigDelRequest req) {
        return ApiResult.ok(writeService.deleteComboTemplate(req));
    }
}
