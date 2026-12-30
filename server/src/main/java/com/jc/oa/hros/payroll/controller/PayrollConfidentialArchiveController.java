package com.jc.oa.hros.payroll.controller;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.PayrollArchiveCellSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollArchiveSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollSettlementSaveRequest;
import com.jc.oa.hros.payroll.service.PayrollArchiveWriteService;
import com.jc.oa.hros.payroll.service.PayrollSettlementWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 薪资档案/结算写端点 (刀2 V151): POST /api/payroll/archive|settlement/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (SAL-1059~1069), 成功路径落操作记录。
 */
@Tag(name = "薪酬-员工薪资", description = "定薪/调薪/删版本 + 结算登记/删除")
@RestController
@RequestMapping("/api/payroll-confidential")
@RequiredArgsConstructor
public class PayrollConfidentialArchiveController {

    private final PayrollArchiveWriteService archiveWriteService;
    private final PayrollSettlementWriteService settlementWriteService;

    @RequiresPoint(PayrollConfidentialConstants.CONF_ARCHIVE_EDIT_POINT)
    @PostMapping("/archive/save")
    @Operation(summary = "定薪/调薪 (落新版本)", description = "source 1 定薪/2 调薪 (SAL-1069); "
            + "员工须在册在职 (SAL-1059); 明细逐项存在且金额非负 (SAL-1060); 同员工同生效日唯一 (SAL-1061); "
            + "版本只增不改 —— 调薪即落新版本, 历史版本留痕")
    public ApiResult<Long> save(@Valid @RequestBody PayrollArchiveSaveRequest req) {
        return ApiResult.ok(archiveWriteService.save(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_ARCHIVE_EDIT_POINT)
    @PostMapping("/archive/cell")
    @Operation(summary = "基准表格改一格 (同日覆盖)", description = "生效日恒为所选月份的 1 号; 同人同日已有版本 "
            + "= 覆盖 (旧版逻辑删, 新版 = 旧版全项 + 本次改的项); amount 空 = 清空该项目 (回到项目统一金额), "
            + "清到空明细仍可保存; 服务端按员工事务级串行化 (D40), 其它生效日版本 (含未来调薪) 不动; "
            + "数据范围外 SAL-1097 / 非本组基准值项目 SAL-1125 / 生效年月不合法 SAL-1126 / 金额不合法 SAL-1060")
    public ApiResult<Void> saveCell(@Valid @RequestBody PayrollArchiveCellSaveRequest req) {
        archiveWriteService.saveCell(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_ARCHIVE_EDIT_POINT)
    @PostMapping("/archive/delete")
    @Operation(summary = "删除档案版本", description = "逻辑删; 已生成计薪单的列值是快照不受影响")
    public ApiResult<Void> delete(@Valid @RequestBody PayrollIdRequest req) {
        archiveWriteService.delete(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_SETTLEMENT_EDIT_POINT)
    @PostMapping("/settlement/save")
    @Operation(summary = "离职结算登记/编辑", description = "员工唯一 (SAL-1064); 结算日不得早于入职日 "
            + "(SAL-1065); 离职日期登记手填 (离职单联动回写在人事侧, 自研定案); 应结总额人工核定")
    public ApiResult<Long> saveSettlement(@Valid @RequestBody PayrollSettlementSaveRequest req) {
        return ApiResult.ok(settlementWriteService.saveSettlement(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_SETTLEMENT_EDIT_POINT)
    @PostMapping("/settlement/delete")
    @Operation(summary = "删除结算单", description = "逻辑删")
    public ApiResult<Void> deleteSettlement(@Valid @RequestBody PayrollIdRequest req) {
        settlementWriteService.deleteSettlement(req);
        return ApiResult.ok(null);
    }
}
