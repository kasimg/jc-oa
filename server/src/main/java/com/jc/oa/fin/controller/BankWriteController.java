package com.jc.oa.fin.controller;

import com.jc.oa.fin.FinConstants;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.fin.dto.BatchAddRequest;
import com.jc.oa.fin.dto.FinBatchRowView;
import com.jc.oa.fin.dto.FinFlowRowView;
import com.jc.oa.fin.dto.FinRuleRowView;
import com.jc.oa.fin.dto.BatchSettleRequest;
import com.jc.oa.fin.dto.FlowAddRequest;
import com.jc.oa.fin.dto.FlowExcludeRequest;
import com.jc.oa.fin.dto.RuleSaveRequest;
import com.jc.oa.fin.dto.RuleToggleRequest;
import com.jc.oa.fin.dto.WriteOffRequest;
import com.jc.oa.fin.service.BankMatchWriteService;
import com.jc.oa.fin.service.BankWriteService;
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
 * 银行流水写端点 (E4 + , 契约 fin.md §2) —— 动作式 POST /api/bank/&lt;action&gt;,
 * 动作名 = 本仓前端 src/data/banks.ts 的写函数 (E4 五枚: saveRule/toggleRule/addBatch/
 * settleBatch/confirmWriteOff; 起再转两枚纯本地函数: manualAddFlow/excludeRefund,
 * 并把 confirmWriteOffNoDoc 并入 /writeoff 的「无单据」kind)。
 *
 * <p>抓包零写样本, 形状属本仓自定义; HTTP 恒 200, 业务失败走 envelope code。
 * 返回体一律是「写后回读的那一行」, 与 bootstrap 的 bankRules/bankBatches/bankFlows 行同形,
 * 前端拿它原地覆盖那一行即可与刷新后的库态一致。</p>
 *
 * <p>bankFlows 行脱敏走 4.2 新链: {@link FinFlowRowView} 挂 @JsonFilter+@Masked(HIDE),
 * 判定源 fieldAcl.hide=["amount"] 与老链 echo 删 amount 同效 (规则/批次两键无标注不接)。</p>
 */
@Tag(name = "银行流水", description = "解析规则维护 / 导入批次确认 / 支出核销")
@RestController
@RequestMapping("/api/bank")
@RequiredArgsConstructor
public class BankWriteController {

    private final BankWriteService writeService;
    private final BankMatchWriteService matchWriteService;
    @RequiresPoint(FinConstants.BANK_RULE_POINT)
    @PostMapping("/rule-save")
    @Operation(summary = "新增/编辑解析规则", description = "id 缺省即新增; 六键整表单覆盖, 银行与主体按账户带出")
    public ApiResult<FinRuleRowView> saveRule(@Valid @RequestBody RuleSaveRequest req) {
        return ApiResult.ok(writeService.saveRule(req));
    }

    @RequiresPoint(FinConstants.BANK_RULE_POINT)
    @PostMapping("/rule-toggle")
    @Operation(summary = "启用/停用解析规则", description = "只翻转 enabled 一列")
    public ApiResult<FinRuleRowView> toggleRule(@Valid @RequestBody RuleToggleRequest req) {
        return ApiResult.ok(writeService.toggleRule(req.id()));
    }

    @RequiresPoint(FinConstants.BANK_IMPORT_POINT)
    @PostMapping("/batch-add")
    @Operation(summary = "导入对账单生成待确认批次",
            description = "只记账户/文件名/行数三件事: 本仓前端不解析文件内容, 不产 bank_flow 行")
    public ApiResult<FinBatchRowView> addBatch(@Valid @RequestBody BatchAddRequest req) {
        return ApiResult.ok(writeService.addBatch(req));
    }

    @RequiresPoint(FinConstants.BANK_IMPORT_POINT)
    @PostMapping("/batch-settle")
    @Operation(summary = "确认落表/剔除批次", description = "仅待确认批次可操作, 之后不可撤销 (V19 BR-FLOW-2)")
    public ApiResult<FinBatchRowView> settleBatch(@Valid @RequestBody BatchSettleRequest req) {
        return ApiResult.ok(writeService.settleBatch(req));
    }

    @RequiresPoint(FinConstants.BANK_IMPORT_POINT)
    @PostMapping("/flow-add")
    @Operation(summary = "手工录入单笔流水 (L06)",
            description = "真插 bank_flow 行, 分类留空走未归类池 (v14); 金额须>0, 账户简称反解")
    public ApiResult<FinFlowRowView> addFlow(@Valid @RequestBody FlowAddRequest req) {
        return ApiResult.ok(writeService.addFlow(req));
    }

    @RequiresPoint(FinConstants.BANK_IMPORT_POINT)
    @PostMapping("/flow-exclude")
    @Operation(summary = "确认为退款并剔除 (L06)",
            description = "excluded=2 一次性; 非待核销支出拒 FIN-0009; 读侧 state 现算「已剔除」")
    public ApiResult<FinFlowRowView> excludeFlow(@Valid @RequestBody FlowExcludeRequest req) {
        return ApiResult.ok(writeService.excludeFlow(req.flowId()));
    }

    @RequiresPoint(FinConstants.FLOW_MATCH_POINT)
    @PostMapping("/writeoff")
    @Operation(summary = "支出流水核销",
            description = "插一条 live 核销关系; 流水 state/writeOffTo/proj 由读侧现算; "
                    + "L06 起 kind=无单据 允许空 docId (强制表态落 note, 项目可空挂)")
    public ApiResult<FinFlowRowView> writeOff(@Valid @RequestBody WriteOffRequest req) {
        return ApiResult.ok(matchWriteService.writeOff(req));
    }
}
