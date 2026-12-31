package com.jc.oa.fin.controller;

import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.fin.FinConstants;
import com.jc.oa.fin.dto.FinAccountsReadResult;
import com.jc.oa.fin.dto.FinBatchesReadResult;
import com.jc.oa.fin.dto.FinCashExpenseReadResult;
import com.jc.oa.fin.dto.FinCoAcctsReadResult;
import com.jc.oa.fin.dto.FinCostHookReadResult;
import com.jc.oa.fin.dto.FinCostsReadResult;
import com.jc.oa.fin.dto.FinExpMapReadResult;
import com.jc.oa.fin.dto.FinExpTreeReadResult;
import com.jc.oa.fin.dto.FinFlowsReadResult;
import com.jc.oa.fin.dto.FinRulesReadResult;
import com.jc.oa.fin.service.CoAcctQueryService;
import com.jc.oa.fin.service.ExpQueryService;
import com.jc.oa.fin.service.FinCashExpenseQuery;
import com.jc.oa.fin.service.FinQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 财务域九读键读端点 (B7a 银行四键 + B7b 成本五键, bootstrap 退役): GET /api/bankAccounts、
 * /api/bankFlows、/api/bankRules、/api/bankBatches、/api/costs、/api/expTree、/api/expMap、
 * /api/costHook、/api/coAccounts —— 键名 = readKey = 现 policy 键, 经 {@link ReadGate}
 * 过闸出壳 {rows, hiddenColumns}; 数据源与 {@link FinQueryService} 同一 QueryService 组
 * (B1a 两口一源先例, B9b 聚合退役后为唯一读轨)行裁/fieldAcl 语义与聚合同链零漂移
 * (ReadGateParityTest)。bankFlows 显式校验 {@code act:bank.view}，coAccounts 显式校验 {@code act:coacct.view}；
 * costs 与 finCashExpense 切 {@code serverFiltered} 按 {@code ProjectTabScopeRules} 裁行；
 * fieldAcl 序列化期 hide (balance/amount) 照常生效。
 */
@Tag(name = "财务域", description = "成本台账/支出分类/对公账户/银行流水/解析规则/导入批次/公司账户 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FinReadController {

    private static final String POINT_BANK_VIEW = "act:bank.view";
    private static final String POINT_COACCT_VIEW = "act:coacct.view";

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final FinQueryService finQueryService;
    private final FinCashExpenseQuery finCashExpenseQuery;
    private final ExpQueryService expQueryService;
    private final CoAcctQueryService coAcctQueryService;

    @GetMapping("/bankAccounts")
    @Operation(summary = "对公账户行集",
            description = "ReadGate 过闸 (scope=all 全量直发); 行 8 键全活零可砍直发; fieldAcl 序列化期 "
                    + "hide 照常生效 (balance HIDE money)")
    public ApiResult<FinAccountsReadResult> bankAccounts() {
        return ApiResult.ok(gate.page(FinConstants.KEY_BANK_ACCOUNTS,
                finQueryService.bankAccounts(), roles.current(), FinAccountsReadResult::new));
    }

    @GetMapping("/bankFlows")
    @Operation(summary = "银行流水行集",
            description = "显式校验 act:bank.view + ReadGate 过闸; 行全键活零可砍直发 (核销态/项目归属服务端"
                    + "现算, projName 为 Q-C 项目显示格 VISIBLE 默认); amount HIDE money")
    public ApiResult<FinFlowsReadResult> bankFlows() {
        Object rows = pointGate.holds(POINT_BANK_VIEW) ? finQueryService.bankFlows() : null;
        return ApiResult.ok(gate.page(FinConstants.KEY_BANK_FLOWS,
                rows, roles.current(), FinFlowsReadResult::new));
    }

    @GetMapping("/bankRules")
    @Operation(summary = "解析规则行集",
            description = "ReadGate 过闸 (scope=all 全量直发); 行 6 键全活零可砍直发 (规则页签表格+表单)")
    public ApiResult<FinRulesReadResult> bankRules() {
        return ApiResult.ok(gate.page(FinConstants.KEY_BANK_RULES,
                finQueryService.bankRules(), roles.current(), FinRulesReadResult::new));
    }

    @GetMapping("/bankBatches")
    @Operation(summary = "导入批次行集",
            description = "ReadGate 过闸 (scope=all 全量直发); 行 6 键全活零可砍直发 (批次页签表格)")
    public ApiResult<FinBatchesReadResult> bankBatches() {
        return ApiResult.ok(gate.page(FinConstants.KEY_BANK_BATCHES,
                finQueryService.bankBatches(), roles.current(), FinBatchesReadResult::new));
    }

    @GetMapping("/costs")
    @Operation(summary = "成本台账行集",
            description = "ReadGate pageByProjectTabs (scope=serverFiltered: 持 act:project.tab.all 全量, 否则按项目页签可见范围裁); "
                    + "行 4 键全活零可砍直发; fieldAcl 序列化期 hide 照常生效 (amount HIDE money)")
    public ApiResult<FinCostsReadResult> costs() {
        return ApiResult.ok(gate.pageByProjectTabs(FinConstants.KEY_COSTS,
                finQueryService.costs(), roles.current(), pointGate, FinCostsReadResult::new));
    }

    @GetMapping("/expTree")
    @Operation(summary = "支出分类树行集",
            description = "ReadGate 过闸 (scope=all 全量直发); 深度优先展平 (先父后子, 同层按 E 编码"
                    + "末段数字升序), 与聚合 toMap 桥同形同序; 行 5 键全活零可砍直发 (树页/定档/台账/细目同源)")
    public ApiResult<FinExpTreeReadResult> expTree() {
        return ApiResult.ok(gate.page(FinConstants.KEY_EXP_TREE,
                expQueryService.treeViews(), roles.current(), FinExpTreeReadResult::new));
    }

    @GetMapping("/expMap")
    @Operation(summary = "备注映射行集",
            description = "ReadGate 过闸 (scope=all 全量直发); id ASC; 行 3 键全活零可砍直发 "
                    + "(映射页签表格 + 流水备注左匹配)")
    public ApiResult<FinExpMapReadResult> expMap() {
        return ApiResult.ok(gate.page(FinConstants.KEY_EXP_MAP,
                expQueryService.noteMapViews(), roles.current(), FinExpMapReadResult::new));
    }

    @GetMapping("/costHook")
    @Operation(summary = "分类挂点复合键",
            description = "ReadGate 过闸 (scope=all 全量直发); 复合键非行集, rows 装 {settle, salary, logs} "
                    + "单对象 (壳形不破例, 能装 rows 壳就装)")
    public ApiResult<FinCostHookReadResult> costHook() {
        return ApiResult.ok(gate.page(FinConstants.KEY_COST_HOOK,
                expQueryService.hookStateView(), roles.current(), FinCostHookReadResult::new));
    }

    @GetMapping("/finCashExpense")
    @Operation(summary = "实付支出聚合行集 (看板后台化)",
            description = "ReadGate pageByProjectTabs (scope=serverFiltered: 持 act:project.tab.all 全量, 否则按项目页签可见范围裁); "
                    + "行 = 实付两腿 (流水核销/无单据补认) + 按单已核销合计行"
                    + "(src=核销合计, doc=单号), 喂 web 收支看板现金流两腿与单据挂载去重; "
                    + "无 @Masked 字段零 fieldAcl 格, hiddenColumns 恒空")
    public ApiResult<FinCashExpenseReadResult> finCashExpense() {
        return ApiResult.ok(gate.pageByProjectTabs(FinConstants.KEY_FIN_CASH_EXPENSE,
                finCashExpenseQuery.cashExpenseRows(), roles.current(), pointGate,
                FinCashExpenseReadResult::new));
    }

    @GetMapping("/coAccounts")
    @Operation(summary = "公司账户行集",
            description = "显式校验 act:coacct.view + ReadGate 过闸; live 账户 id ASC, logs 组内新在前; "
                    + "行 6 键全活零可砍直发 (/coacct 页表格+删除引用判定)")
    public ApiResult<FinCoAcctsReadResult> coAccounts() {
        Object rows = pointGate.holds(POINT_COACCT_VIEW) ? coAcctQueryService.coAcctViews() : null;
        return ApiResult.ok(gate.page(FinConstants.KEY_CO_ACCOUNTS,
                rows, roles.current(), FinCoAcctsReadResult::new));
    }
}
