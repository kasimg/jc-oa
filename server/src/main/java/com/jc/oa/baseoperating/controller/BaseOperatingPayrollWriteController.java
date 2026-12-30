package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingPayrollPeriodRequest;
import com.jc.oa.baseoperating.service.BaseOperatingPayrollWriteService;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.BasePerfRuleDeleteRequest;
import com.jc.oa.hros.payroll.dto.BasePerfRuleSaveRequest;
import com.jc.oa.hros.payroll.dto.BasePerfRuleView;
import com.jc.oa.hros.payroll.dto.PayrollArchiveCellSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollArchiveSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollBaseImportResult;
import com.jc.oa.hros.payroll.dto.PayrollBaseImportTemplateView;
import com.jc.oa.hros.payroll.dto.PayrollGroupDetailView;
import com.jc.oa.hros.payroll.dto.PayrollGroupSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollItemSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollItemView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyBatchView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyCancelRequest;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyDetailView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyEditValueRequest;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyExportView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyPeriodRequest;
import com.jc.oa.hros.payroll.dto.PayrollTemplateSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollTemplateView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 基地经营-基地薪酬写端点 (ticket 07):
 * 全部写接口统一挂 baseoperating.payroll, 严守单基地访问范围与 (zone=2, base_id) 隔离。
 */
@Tag(name = "基地经营-基地薪酬写", description = "基地薪资项 / 模板 / 薪资设置 / 个人定薪及导入 / 月度算薪及导入")
@RestController
@RequestMapping("/api/base-operating/payroll")
@RequiredArgsConstructor
public class BaseOperatingPayrollWriteController {

    private final BaseOperatingPayrollWriteService writeService;

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/item/save")
    @Operation(summary = "新增/编辑基地薪资项目")
    public ApiResult<PayrollItemView> saveItem(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollItemSaveRequest req) {
        return ApiResult.ok(writeService.saveItem(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/item/toggle")
    @Operation(summary = "启停基地薪资项目")
    public ApiResult<PayrollItemView> toggleItem(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollIdRequest req) {
        return ApiResult.ok(writeService.toggleItem(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/item/delete")
    @Operation(summary = "删除基地薪资项目")
    public ApiResult<Void> deleteItem(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollIdRequest req) {
        writeService.deleteItem(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/template/save")
    @Operation(summary = "新增/编辑基地计薪模板")
    public ApiResult<PayrollTemplateView> saveTemplate(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollTemplateSaveRequest req) {
        return ApiResult.ok(writeService.saveTemplate(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/template/delete")
    @Operation(summary = "删除基地计薪模板")
    public ApiResult<Void> deleteTemplate(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollIdRequest req) {
        writeService.deleteTemplate(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/group/save")
    @Operation(summary = "保存基地考勤组薪资配置")
    public ApiResult<PayrollGroupDetailView> saveGroup(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollGroupSaveRequest req) {
        return ApiResult.ok(writeService.saveGroup(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/archive/save")
    @Operation(summary = "新增基地员工定薪/调薪版本")
    public ApiResult<Long> saveArchive(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollArchiveSaveRequest req) {
        return ApiResult.ok(writeService.saveArchive(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/archive/cell")
    @Operation(summary = "基地个人定薪单格保存")
    public ApiResult<Void> saveArchiveCell(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollArchiveCellSaveRequest req) {
        writeService.saveArchiveCell(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/archive/delete")
    @Operation(summary = "删除基地个人定薪版本")
    public ApiResult<Void> deleteArchive(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollIdRequest req) {
        writeService.deleteArchive(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/archive/import-template")
    @Operation(summary = "下载基地个人定薪导入模板")
    public ApiResult<PayrollBaseImportTemplateView> archiveImportTemplate(
            @RequestParam(required = false) Long baseId) {
        return ApiResult.ok(writeService.archiveImportTemplate(baseId));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/archive/import")
    @Operation(summary = "Excel 批量导入基地个人定薪")
    public ApiResult<PayrollBaseImportResult> importArchives(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String enableDate,
            @RequestParam("file") MultipartFile file) {
        return ApiResult.ok(writeService.importArchives(baseId, enableDate, file));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/calculate")
    @Operation(summary = "基地月度计薪单补建与算薪（旁路本部社保）")
    public ApiResult<PayrollMonthlyBatchView> calculateMonthlies(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollMonthlyPeriodRequest req) {
        return ApiResult.ok(writeService.calculateMonthlies(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/confirm")
    @Operation(summary = "基地月度计薪封账锁定")
    public ApiResult<PayrollMonthlyBatchView> confirmMonthlies(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollMonthlyPeriodRequest req) {
        return ApiResult.ok(writeService.confirmMonthlies(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/cancel-confirm")
    @Operation(summary = "基地月度计薪反封账解锁")
    public ApiResult<PayrollMonthlyBatchView> cancelConfirmMonthlies(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollMonthlyCancelRequest req) {
        return ApiResult.ok(writeService.cancelConfirmMonthlies(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/edit-value")
    @Operation(summary = "基地月度计薪单手填项改值（个税/补贴/扣款）")
    public ApiResult<PayrollMonthlyDetailView> editMonthlyValue(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollMonthlyEditValueRequest req) {
        return ApiResult.ok(writeService.editMonthlyValue(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/import-template")
    @Operation(summary = "下载基地月度个税/补贴/扣款导入模板")
    public ApiResult<PayrollBaseImportTemplateView> monthlyImportTemplate(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BaseOperatingPayrollPeriodRequest req) {
        return ApiResult.ok(writeService.monthlyImportTemplate(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/import")
    @Operation(summary = "Excel 批量导入基地月度个税/补贴/扣款")
    public ApiResult<PayrollBaseImportResult> importMonthlyValues(
            @RequestParam(required = false) Long baseId,
            @RequestParam String groupId,
            @RequestParam int year,
            @RequestParam int month,
            @RequestParam("file") MultipartFile file) {
        return ApiResult.ok(writeService.importMonthlyValues(baseId, groupId, year, month, file));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/monthly/export")
    @Operation(summary = "基地月度计薪单 Excel 导出")
    public ApiResult<PayrollMonthlyExportView> exportMonthlies(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollMonthlyPeriodRequest req) {
        return ApiResult.ok(writeService.exportMonthlies(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/perf-rule/save")
    @Operation(summary = "新增/编辑基地项目绩效规则")
    public ApiResult<BasePerfRuleView> savePerfRule(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BasePerfRuleSaveRequest req) {
        return ApiResult.ok(writeService.savePerfRule(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/perf-rule/delete")
    @Operation(summary = "删除基地项目绩效规则")
    public ApiResult<Void> deletePerfRule(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BasePerfRuleDeleteRequest req) {
        writeService.deletePerfRule(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/perf-reconcile/export")
    @Operation(summary = "导出基地项目绩效核对快照 Excel")
    public ApiResult<PayrollMonthlyExportView> exportPerfReconcile(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody PayrollMonthlyPeriodRequest req) {
        return ApiResult.ok(writeService.exportPerfReconcile(baseId, req));
    }
}
