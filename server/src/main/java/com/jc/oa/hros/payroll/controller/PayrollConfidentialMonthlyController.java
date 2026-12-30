package com.jc.oa.hros.payroll.controller;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyBatchView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyCancelRequest;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyDetailView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyEditValueRequest;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyExportRequest;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyExportView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyPeriodRequest;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyRevertRequest;
import com.jc.oa.hros.payroll.service.PayrollMonthlyCalculateWriteService;
import com.jc.oa.hros.payroll.service.PayrollMonthlyExportService;
import com.jc.oa.hros.payroll.service.PayrollMonthlyQueryService;
import com.jc.oa.hros.payroll.service.PayrollMonthlyValueWriteService;
import com.jc.oa.hros.payroll.service.PayrollMonthlyWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 月度计薪单写端点 (薪酬第二刀算薪引擎): POST /api/payroll/monthly/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (SAL-104x/113x)。
 * 状态机 (决策基线2): calculate(1/2 → 2 已计算) → confirm(2 → 3 锁定),
 * cancel-confirm 仅管理端整批回 1 (工资条已发送时须理由+勾选); edit-value 人工改值 (C-2 分流:
 * 固定列/手填列持久值回 1 dirty, 引擎列覆盖贴片状态不动) + revert-value 贴片恢复。
 * V292 整组封账刀: 「生成」端点下线 (D19), 计算按考勤组封账名单快照补建。
 */
@Tag(name = "薪酬-计薪单", description = "月计薪单计算/确认/取消确认/改值 (第二刀算薪引擎)")
@RestController
@RequestMapping("/api/payroll-confidential/monthly")
@RequiredArgsConstructor
public class PayrollConfidentialMonthlyController {

    private final PayrollMonthlyWriteService writeService;
    private final PayrollMonthlyValueWriteService valueWriteService;
    private final PayrollMonthlyCalculateWriteService calculateWriteService;
    private final PayrollMonthlyQueryService monthlyQueryService;
    private final PayrollMonthlyExportService monthlyExportService;

    @RequiresPoint(PayrollConfidentialConstants.CONF_MONTHLY_EDIT_POINT)
    @PostMapping("/calculate")
    @Operation(summary = "计算月计薪单", description = "整批重做 (= 重算): 考勤组停用/未封账拒 (SAL-1048/1133, "
            + "未封账不产任何单) → 按封账名单快照补建缺单 → 批态闸 (含锁定单拒 SAL-1043, 空批不拒) → "
            + "事实闸 (任务量结/日报结算) → 逐单按当前模板重建列 → 三合计与社保台账先清再写, "
            + "成功后刷新计薪批记录")
    public ApiResult<PayrollMonthlyBatchView> calculate(@Valid @RequestBody PayrollMonthlyPeriodRequest req) {
        return ApiResult.ok(calculateWriteService.calculate(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_MONTHLY_EDIT_POINT)
    @PostMapping("/confirm")
    @Operation(summary = "确认锁月", description = "整批「已计算」→「已确认锁定」; 存在待计算单拒 "
            + "SAL-1042 (须先算齐), 已含锁定单拒 SAL-1043; 考勤组当月已解封拒 SAL-1134, "
            + "最近整批计算早于考勤封账拒 SAL-1135; 锁定后任何改值/重算拒")
    public ApiResult<PayrollMonthlyBatchView> confirm(@Valid @RequestBody PayrollMonthlyPeriodRequest req) {
        return ApiResult.ok(writeService.confirm(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_MONTHLY_EDIT_POINT)
    @PostMapping("/export")
    @Operation(summary = "月表 Excel 导出", description = "组×月全量行, 按「嘉创7月份工资表」26 列模板出 .xlsx "
            + "(A 姓名/B 系统登录名/C 月报实出勤, D~Z 固定列 + 未匹配项按类别追加); xlsxBase64 由前端解码落盘; "
            + "导出前考勤闸: 任一行无月报或月报未确认整单拒导并点名 (SAL-1131)")
    public ApiResult<PayrollMonthlyExportView> export(
            @Valid @RequestBody PayrollMonthlyExportRequest req) {
        return ApiResult.ok(monthlyExportService.exportExcel(
                OrgIdUtils.parseOrNull(req.groupId()), req.year(), req.month(),
                req.keyword(), req.colFilters(), req.sortKey(), req.sortDir()));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_MONTHLY_EDIT_POINT)
    @PostMapping("/cancel-confirm")
    @Operation(summary = "取消确认 (仅管理端)", description = "整批「已确认锁定」→「待计算」〔自研定案: "
            + "解锁强制重算再确认, 不保留旧值直确〕; 批内存在非锁定单拒 SAL-1051; 当月工资条已发送给本组员工时 "
            + "须填理由并勾选「已在内部群通知」(拒 SAL-1136), 通过后向相关员工发站内信与 App 推送")
    public ApiResult<PayrollMonthlyBatchView> cancelConfirm(@Valid @RequestBody PayrollMonthlyCancelRequest req) {
        return ApiResult.ok(writeService.cancelConfirm(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_MONTHLY_EDIT_POINT)
    @PostMapping("/edit-value")
    @Operation(summary = "人工改值 (C-2 分流)", description = "kind 1 固定列/手填列 = 持久值直改 (锁定拒 "
            + "SAL-1043, 个税聚合列拒 SAL-1045, 列不在快照拒 SAL-1046), 改后单据回「待计算」dirty; "
            + "引擎列 (stage 1) = 覆盖贴片 (状态不动, 原计算值留档, 派生面即时刷新); "
            + "三来源落行级留痕, 回显单张详情")
    public ApiResult<PayrollMonthlyDetailView> editValue(@Valid @RequestBody PayrollMonthlyEditValueRequest req) {
        return ApiResult.ok(valueWriteService.editValue(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_MONTHLY_EDIT_POINT)
    @PostMapping("/revert-value")
    @Operation(summary = "覆盖贴片恢复 (C-2)", description = "撤引擎列覆盖贴片回原计算值 (定案 14 可恢复), "
            + "派生面即时刷新; 无贴片拒 SAL-1121, 锁定拒 SAL-1043; 留痕 revert·手动恢复; 回显单张详情")
    public ApiResult<PayrollMonthlyDetailView> revertValue(@Valid @RequestBody PayrollMonthlyRevertRequest req) {
        return ApiResult.ok(valueWriteService.revertValue(req));
    }
}
