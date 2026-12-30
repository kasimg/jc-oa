package com.jc.oa.hros.approval.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.approval.ApprovalAppendScopeConstants;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.dto.ApprovalBaseCandidatesReadResult;
import com.jc.oa.hros.approval.dto.ApprovalCandidatesReadResult;
import com.jc.oa.hros.approval.dto.ApprovalCoAccountCandidatesReadResult;
import com.jc.oa.hros.approval.dto.ApprovalProjectCandidatesReadResult;
import com.jc.oa.hros.approval.dto.ApprovalDetailReadResult;
import com.jc.oa.hros.approval.dto.ApprovalFlowDefReadResult;
import com.jc.oa.hros.approval.dto.ApprovalFlowDefView;
import com.jc.oa.hros.approval.dto.ApprovalHandledFacetsReadResult;
import com.jc.oa.hros.approval.dto.ApprovalHandledReadResult;
import com.jc.oa.hros.approval.dto.ApprovalListFilterRequest;
import com.jc.oa.hros.approval.dto.ApprovalListQueryParams;
import com.jc.oa.hros.approval.dto.ApprovalMineFacetsReadResult;
import com.jc.oa.hros.approval.dto.ApprovalMineReadResult;
import com.jc.oa.hros.approval.dto.ApprovalPatchCardUsageReadResult;
import com.jc.oa.hros.approval.dto.ApprovalRoutesReadResult;
import com.jc.oa.hros.approval.dto.ApprovalTodoFacetsReadResult;
import com.jc.oa.hros.approval.dto.ApprovalTodoReadResult;
import com.jc.oa.hros.approval.mapping.ApprovalMapping;
import com.jc.oa.hros.approval.service.ApprovalFlowDefWriteService;
import com.jc.oa.hros.approval.service.ApprovalAppendScopeQueryService;
import com.jc.oa.hros.approval.service.ApprovalAllQueryService;
import com.jc.oa.hros.approval.service.ApprovalListQueryService;
import com.jc.oa.hros.approval.service.ApprovalQueryService;
import com.jc.oa.hros.approval.service.ApprovalRouteQueryService;
import com.jc.oa.hros.approval.service.ApprovalSingleChoiceQueryService;
import com.jc.oa.hros.approval.util.ApprovalFilterUtils;
import com.jc.oa.hros.org.util.OrgIdUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审批域读端点 (B9b 唯一读轨): GET /api/approval/* 经 {@link ReadGate} 过闸出壳
 * {rows, hiddenColumns}; 一期读键全部 readAcl=["*"] (登录即可读), scope=all ——
 * 「待我审批/我发起/已处理/计数」的用户隔离在域内查询谓词完成 (按会话 id 过滤,
 * 不靠 policy scope; 与原站数据范围 perm_code=approvals 的差异登记 approval.md 回填)。
 */
@Tag(name = "审批-单据", description = "待我审批/我发起的/已处理/详情轨迹/视角计数 (读)")
@RestController
@RequestMapping("/api/approval")
@RequiredArgsConstructor
public class ApprovalReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final ApprovalQueryService queryService;
    private final ApprovalListQueryService listQueryService;
    private final ApprovalAllQueryService allQueryService;
    private final ApprovalRouteQueryService routeQueryService;
    private final ApprovalFlowDefWriteService flowDefWriteService;
    private final ApprovalAppendScopeQueryService appendScopeQueryService;
    private final ApprovalSingleChoiceQueryService singleChoiceQueryService;

    @GetMapping("/todo")
    @Operation(summary = "待我审批分页", description = "审批中且当前节点指针指向当前会话的单据, id 倒序; "
            + "兼容 formType/status/kw 与 colFilters/sortKey/sortDir")
    public ApiResult<ApprovalTodoReadResult> todo(
            ApprovalListQueryParams query,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_TODO,
                listQueryService.todoPage(ApprovalFilterUtils.toFilter(query), page, size),
                roles.current(), ApprovalTodoReadResult::new));
    }

    @GetMapping("/todo/facets")
    @Operation(summary = "待我审批列交叉分面", description = "跳过 facetCol 自身条件计算联动候选项与命中数, "
            + "严格共享待我审批范围谓词, limit 默认并封顶 200")
    public ApiResult<ApprovalTodoFacetsReadResult> todoFacets(
            ApprovalListQueryParams query,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_TODO,
                listQueryService.todoFacets(ApprovalFilterUtils.toFilter(query), facetCol, facetKw, limit),
                roles.current(), ApprovalTodoFacetsReadResult::new));
    }

    @GetMapping("/mine")
    @Operation(summary = "我发起的分页", description = "兼容 formType/status/kw 与 colFilters/sortKey/sortDir; "
            + "all=true = 管理员全局视角 (全部人员, 非 admin 拒 APR-1147)")
    public ApiResult<ApprovalMineReadResult> mine(
            ApprovalListQueryParams query,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size,
            @RequestParam(required = false) Boolean all) {
        ApprovalListFilterRequest filter = ApprovalFilterUtils.toFilter(query);
        var rows = Boolean.TRUE.equals(all)
                ? allQueryService.allPage(filter, page, size)
                : listQueryService.minePage(filter, page, size);
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_MINE, rows,
                roles.current(), ApprovalMineReadResult::new));
    }

    @GetMapping("/mine/facets")
    @Operation(summary = "我发起的列交叉分面", description = "跳过 facetCol 自身条件计算联动候选项与命中数, "
            + "all=true 须 admin (否则 APR-1147), limit 默认并封顶 200")
    public ApiResult<ApprovalMineFacetsReadResult> mineFacets(
            ApprovalListQueryParams query,
            @RequestParam(required = false) Boolean all,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        ApprovalListFilterRequest filter = ApprovalFilterUtils.toFilter(query);
        var rows = Boolean.TRUE.equals(all)
                ? allQueryService.allFacets(filter, facetCol, facetKw, limit)
                : listQueryService.mineFacets(filter, facetCol, facetKw, limit);
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_MINE, rows,
                roles.current(), ApprovalMineFacetsReadResult::new));
    }

    @GetMapping("/handled")
    @Operation(summary = "已处理分页", description = "我动作过的审批节点一节点一行 (同人同单多节点各出各的), "
            + "兼容 formType/status/kw 与 colFilters/sortKey/sortDir")
    public ApiResult<ApprovalHandledReadResult> handled(
            ApprovalListQueryParams query,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_HANDLED,
                listQueryService.handledPage(ApprovalFilterUtils.toFilter(query), page, size),
                roles.current(), ApprovalHandledReadResult::new));
    }

    @GetMapping("/handled/facets")
    @Operation(summary = "已处理列交叉分面", description = "跳过 facetCol 自身条件计算联动候选项与命中数, "
            + "严格共享本人已动作节点范围, limit 默认并封顶 200")
    public ApiResult<ApprovalHandledFacetsReadResult> handledFacets(
            ApprovalListQueryParams query,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_HANDLED,
                listQueryService.handledFacets(ApprovalFilterUtils.toFilter(query), facetCol, facetKw, limit),
                roles.current(), ApprovalHandledFacetsReadResult::new));
    }

    @GetMapping("/detail")
    @Operation(summary = "单据详情", description = "单据 + 审批链轨迹 (seq 升序, 含未处理节点); "
            + "查无 APR-1001; 非相关人 (发起人/链上审批人/admin 之外) APR-1060")
    public ApiResult<ApprovalDetailReadResult> detail(@RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_DETAIL,
                queryService.detail(OrgIdUtils.parseOrNull(id)),
                roles.current(), ApprovalDetailReadResult::new));
    }

    @GetMapping("/candidates")
    @Operation(summary = "审批人候选 (V162)", description = "未删账号 id+显示名+启用位全量行 "
            + "(无分页, 演示量级口径), 登录即可读; 发起选人/转交/交接下拉共用 —— "
            + "替代旧「借 /sysadmin/users 的 403 手填兜底」")
    public ApiResult<ApprovalCandidatesReadResult> candidates() {
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_CANDIDATES,
                queryService.candidates(), roles.current(), ApprovalCandidatesReadResult::new));
    }

    @GetMapping("/patchcard/usage")
    @Operation(summary = "补卡月度用量", description = "rows = {used, limit}: used = 补卡日期所在自然月内"
            + "审批中 + 已通过的单数 (workDate 空/非法 = 当前自然月), limit = 考勤组上限优先、未配落"
            + "全局参数 (0 = 不限); 登录即可读, 口径与补卡发起闸同源 (APR-1123)")
    public ApiResult<ApprovalPatchCardUsageReadResult> patchCardUsage(
            @RequestParam(required = false) String workDate) {
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_PATCH_CARD_USAGE,
                queryService.patchCardUsage(workDate), roles.current(),
                ApprovalPatchCardUsageReadResult::new));
    }

    @GetMapping("/project/candidates")
    @Operation(summary = "项目候选 (段 B 实体候选窄端点)", description = "未删且未终止项目 "
            + "id+name 两键全量行 (无分页), 登录即可读 —— 表单候选不等于数据权限 "
            + "(coAccounts/projects 主档读键各有自身档位, 本端点只出选择器所需两键); "
            + "候选域暂定全部未终止项目, 收窄为仅本人参与改 RefMapper 谓词即可")
    public ApiResult<ApprovalProjectCandidatesReadResult> projectCandidates() {
        return ApiResult.ok(gate.page(ApprovalCtrlConstants.KEY_PROJECT_CANDIDATES,
                queryService.projectCandidates(), roles.current(),
                ApprovalProjectCandidatesReadResult::new));
    }

    @GetMapping("/coaccount/candidates")
    @Operation(summary = "公司账户候选 (段 B 实体候选窄端点)", description = "未删账户 "
            + "id+name 两键全量行, name = 「主体·银行·尾号」脱敏识别形态 (完整银行账号是 "
            + "coAccounts 读键 finance 档字段, 不进全员可见面); 登录即可读")
    public ApiResult<ApprovalCoAccountCandidatesReadResult> coAccountCandidates() {
        return ApiResult.ok(gate.page(ApprovalCtrlConstants.KEY_CO_ACCOUNT_CANDIDATES,
                queryService.coAccountCandidates(), roles.current(),
                ApprovalCoAccountCandidatesReadResult::new));
    }

    @GetMapping("/base/candidates")
    @Operation(summary = "基地候选 (基地业务组件候选窄端点)", description = "未删基地 "
            + "id+name 两键全量行 (无分页, 不闸停用位 —— 停用基地在途单重提仍应过), 登录即可读 —— "
            + "表单候选不等于数据权限 (baseInfo 主档读键各有自身域内行裁, 本端点只出选择器所需两键)")
    public ApiResult<ApprovalBaseCandidatesReadResult> baseCandidates() {
        return ApiResult.ok(gate.page(ApprovalCtrlConstants.KEY_BASE_CANDIDATES,
                queryService.baseCandidates(), roles.current(),
                ApprovalBaseCandidatesReadResult::new));
    }

    @GetMapping("/flowdef")
    @Operation(summary = "流程模板 (V163 刀A; 刀2 变体体系退役)", description = "formType 必填; "
            + "rows = {def: 该型默认流程行或空对象, approverUserIds/ccUserIds: 发起侧自选追加"
            + "允许集 (展开后 sys_user id 数组, null = 不限), singleNodes: 单人节点发起选人候选"
            + " (每项 {source, userIds}, 空数组 = 无待选节点)}。发起全员, 树内 initiator 条件"
            + "只做路由分流。登录即可读")
    public ApiResult<ApprovalFlowDefReadResult> flowdef(@RequestParam String formType) {
        Integer type = ApprovalFilterUtils.parseCodeOrNull(formType);
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_FLOW_DEF, flowDefRowsOf(type),
                roles.current(), ApprovalFlowDefReadResult::new));
    }

    /** 流程定义读壳行包 (def / 自选追加允许集 / 单人节点候选; 空 formType 全空壳) */
    private Map<String, Object> flowDefRowsOf(Integer type) {
        var def = type == null ? null : flowDefWriteService.byType(type);
        ApprovalFlowDefView defView = def == null ? null : ApprovalMapping.flowDefView(def);
        Map<String, Object> rows = new LinkedHashMap<>();
        rows.put(ApprovalConstants.FLOW_DEF_ROWS_KEY_DEF, defView == null ? Map.of() : defView);
        rows.putAll(scopeRowsOf(type));
        rows.put(ApprovalConstants.FLOW_DEF_ROWS_KEY_SINGLE_NODES,
                type == null ? List.of() : singleChoiceQueryService.nodesOf(type));
        return rows;
    }

    /** 自选追加/自选范围行 (appendScope 与 choiceScope 各三键) */
    private Map<String, Object> scopeRowsOf(Integer type) {
        ApprovalAppendScopeQueryService.AppendScope appendScope =
                type == null ? null : appendScopeQueryService.appendScopeOf(type);
        ApprovalSingleChoiceQueryService.ChoiceScope choiceScope =
                type == null ? null : singleChoiceQueryService.choiceScopeOf(type);
        Map<String, Object> rows = new LinkedHashMap<>();
        rows.put(ApprovalAppendScopeConstants.FLOW_DEF_KEY_APPROVER_USER_IDS,
                appendScope == null ? null : appendScope.approverUserIds());
        rows.put(ApprovalAppendScopeConstants.FLOW_DEF_KEY_CC_USER_IDS,
                appendScope == null ? null : appendScope.ccUserIds());
        rows.put(ApprovalAppendScopeConstants.FLOW_DEF_KEY_CHOICE_USER_IDS,
                choiceScope == null ? null : choiceScope.choiceUserIds());
        rows.put(ApprovalAppendScopeConstants.FLOW_DEF_KEY_NEEDS_CHOICE,
                choiceScope != null && choiceScope.needsChoice());
        return rows;
    }

    @GetMapping("/routes")
    @Operation(summary = "审批路由规则列表 (V145)", description = "formType 可选筛选 (非法同未筛选); "
            + "priority 升序, 默认分支沉底; 分页不做 (规则量级 ≤ 每型 999 条演示口径)")
    public ApiResult<ApprovalRoutesReadResult> routes(
            @RequestParam(required = false) String formType) {
        Integer type = ApprovalFilterUtils.parseCodeOrNull(formType);
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_ROUTES,
                routeQueryService.routeList(type), roles.current(), ApprovalRoutesReadResult::new));
    }
}
