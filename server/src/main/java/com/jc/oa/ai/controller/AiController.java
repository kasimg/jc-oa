package com.jc.oa.ai.controller;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.dto.AiCustomerResolveRequest;
import com.jc.oa.ai.dto.AiCustomerResolveView;
import com.jc.oa.ai.dto.AiDemandPreviewView;
import com.jc.oa.ai.dto.AiDemandRequest;
import com.jc.oa.ai.dto.AiEmployeeResolveRequest;
import com.jc.oa.ai.dto.AiEmployeeResolveView;
import com.jc.oa.ai.dto.AiMeView;
import com.jc.oa.ai.dto.AiOperatingConfirmRequest;
import com.jc.oa.ai.dto.AiProjectBatchRequest;
import com.jc.oa.ai.dto.AiProjectOptionsView;
import com.jc.oa.ai.dto.AiProjectPreviewView;
import com.jc.oa.ai.dto.AiProjectResolveRequest;
import com.jc.oa.ai.dto.AiProjectResolveView;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.ai.service.AiCustomerResolveService;
import com.jc.oa.ai.service.AiDemandPreviewService;
import com.jc.oa.ai.service.AiDemandQueryService;
import com.jc.oa.ai.service.AiDemandSubmitService;
import com.jc.oa.ai.service.AiEmployeeResolveService;
import com.jc.oa.ai.service.AiKeyQueryService;
import com.jc.oa.ai.service.AiOperatingService;
import com.jc.oa.ai.service.AiProjectOptionsService;
import com.jc.oa.ai.service.AiProjectBatchService;
import com.jc.oa.project.dto.ProjectsReadResult;
import com.jc.oa.ai.service.AiProjectPreviewService;
import com.jc.oa.ai.service.AiProjectQueryService;
import com.jc.oa.ai.service.AiProjectResolveService;
import com.jc.oa.ai.service.AiSettleApplyQueryService;
import com.jc.oa.ai.service.AiSettleBizReturnService;
import com.jc.oa.accounting.dto.ProjectForecastReadResult;
import com.jc.oa.common.web.WebConstants;
import com.jc.oa.demand.dto.DemandDetailReadResult;
import com.jc.oa.settle.dto.OperatingAnalysisReadResult;
import com.jc.oa.settle.dto.SettleAiApplyListView;
import com.jc.oa.settle.dto.SettleBizReturnPreviewView;
import com.jc.oa.settle.dto.SettleBizReturnRequest;
import com.jc.oa.settle.dto.OperatingBoardQuery;
import com.jc.oa.settle.dto.OperatingOverviewReadResult;
import com.jc.oa.settle.dto.ReconcileLedgerDetailReadResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 接入接口 (刀1 + 基础查询刀): GET /api/ai/v1/me 验证 Bearer 密钥身份, 信封为 AiResult;
 * 基础查询口为只读 (权限走 ReadGate 读键收窄链, 非会话写闸面)。
 */
@Tag(name = "AI 接入", description = "外部 Agent 以员工个人密钥调用的版本化接口")
@RestController
@RequestMapping("/api/ai/v1")
@RequiredArgsConstructor
public class AiController {

    private final AiKeyQueryService aiKeyQueryService;
    private final AiCustomerResolveService customerResolveService;
    private final AiEmployeeResolveService employeeResolveService;
    private final AiProjectOptionsService projectOptionsService;
    private final AiProjectPreviewService projectPreviewService;
    private final AiProjectBatchService projectBatchService;
    private final AiProjectQueryService projectQueryService;
    private final AiDemandPreviewService demandPreviewService;
    private final AiDemandSubmitService demandSubmitService;
    private final AiDemandQueryService demandQueryService;
    private final AiOperatingService operatingService;
    private final AiProjectResolveService projectResolveService;
    private final AiSettleApplyQueryService settleApplyQueryService;
    private final AiSettleBizReturnService settleBizReturnService;

    @GetMapping("/me")
    @Operation(summary = "当前密钥身份", description = "返回密钥所属真实账号与当前密钥信息 (只认 Bearer 密钥)")
    public AiResult<AiMeView> me(HttpServletRequest request) {
        AiKeyPrincipal principal = (AiKeyPrincipal) request.getAttribute(
                AiConstants.ATTR_KEY_PRINCIPAL);
        return AiResult.ok(aiKeyQueryService.me(principal));
    }

    @PostMapping("/customers/resolve")
    @Operation(summary = "客户批量匹配", description = "按名称/简称/代号精确匹配 live 客户, 逐项回传候选 (受 customers 读键 + 字段脱敏)")
    public AiResult<AiCustomerResolveView> customersResolve(
            @Valid @RequestBody AiCustomerResolveRequest req) {
        AiCustomerResolveView view = customerResolveService.resolve(req);
        return view.allMatched() ? AiResult.ok(view) : AiResult.needInput(view);
    }

    @PostMapping("/employees/resolve")
    @Operation(summary = "员工批量匹配", description = "按显示名精确匹配员工池, username 可选消歧, 回传角色两键与 onDuty (受 approvalCandidates 读键)")
    public AiResult<AiEmployeeResolveView> employeesResolve(
            @Valid @RequestBody AiEmployeeResolveRequest req) {
        AiEmployeeResolveView view = employeeResolveService.resolve(req);
        return view.allMatched() ? AiResult.ok(view) : AiResult.needInput(view);
    }

    @GetMapping("/projects/options")
    @Operation(summary = "项目业务选项", description = "实时读取客户环节 / 数据类型 / 计价单位 (受 pricingConfig 读键)")
    public AiResult<AiProjectOptionsView> projectsOptions() {
        return AiResult.ok(projectOptionsService.options());
    }

    @PostMapping("/projects/preview")
    @Operation(summary = "项目预检", description = "逐项校验 + 回滚事务复用 create 业务链 (零副作用), 返回逐项问题与汇总")
    public AiResult<AiProjectPreviewView> projectsPreview(
            @Valid @RequestBody AiProjectBatchRequest req) {
        return projectPreviewService.preview(req);
    }

    @PostMapping("/demands/preview")
    @Operation(summary = "需求预检", description = "校验标题/描述/分类/受理人 (缺省回退默认受理人) 与员工授权 (demand.use), 零副作用; 返回待提交内容与逐项问题")
    public AiResult<AiDemandPreviewView> demandsPreview(@RequestBody AiDemandRequest req) {
        return demandPreviewService.preview(req);
    }

    @PostMapping("/demands/submit")
    @Operation(summary = "需求正式提交", description = "实时重校验员工授权 + Idempotency-Key 幂等重放; 提交人=实际员工, 指定有效受理人或默认受理人; 返回需求单视图")
    public ResponseEntity<String> demandsSubmit(
            @RequestHeader(value = AiConstants.IDEMPOTENCY_HEADER, required = false) String idemKey,
            @RequestBody AiDemandRequest req, HttpServletResponse response) {
        AiDemandSubmitService.SubmitResult result = demandSubmitService.submit(idemKey, req);
        response.setHeader(WebConstants.TRACE_HEADER, result.traceId());
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(result.body());
    }

    @GetMapping("/demands/{code:(?!preview$|submit$).+}")
    @Operation(summary = "需求进度跟踪", description = "按需求单号取详情 (提交人/受理人/管理员可见, ReadGate demandDetail 读键), 含处理记录/留言/反馈; 不可见统一 AI-0017")
    public AiResult<DemandDetailReadResult> demandOf(@PathVariable String code) {
        return demandQueryService.demandOf(code);
    }

    @PostMapping("/projects/batch-create")
    @Operation(summary = "项目批量创建", description = "逐项独立成败 + 同名跳过 + Idempotency-Key 幂等重放, 返回原样 JSON 串")
    public ResponseEntity<String> projectsBatchCreate(
            @RequestHeader(value = AiConstants.IDEMPOTENCY_HEADER, required = false) String idemKey,
            @Valid @RequestBody AiProjectBatchRequest req, HttpServletResponse response) {
        AiProjectBatchService.BatchResult result = projectBatchService.batchCreate(idemKey, req);
        response.setHeader(WebConstants.TRACE_HEADER, result.traceId());
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(result.body());
    }

    @PostMapping("/projects/resolve")
    @Operation(summary = "项目检索", description = "按项目名称关键字/项目编号检索当前员工可见存续项目 (ReadGate projects 读键收窄+字段脱敏), 返回项目编号/名称/客户/商务负责人/状态")
    public AiResult<AiProjectResolveView> projectsResolve(
            @RequestBody(required = false) AiProjectResolveRequest req) {
        return projectResolveService.resolve(req);
    }

    @GetMapping("/projects/{id:(?!preview$|batch-create$|options$).+}")
    @Operation(summary = "项目单行核验", description = "按项目编号取聚合行, ReadGate projects 读键收窄链; 不可见/不存在统一 AI-0011")
    public AiResult<ProjectsReadResult> projectOf(@PathVariable String id) {
        return projectQueryService.projectOf(id);
    }

    @GetMapping("/settle/applies")
    @Operation(summary = "结算申请筛选查询", description = "按项目编号/结算周期/供应商/状态集合/批次/仅我负责的商务项目筛选, 经 ReadGate settleApplies 收窄与脱敏, 返回单号/状态/版本/批次号/金额与商务退回只读提示")
    public AiResult<SettleAiApplyListView> settleApplies(
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String batch,
            @RequestParam(required = false, defaultValue = "false") boolean onlyMyBiz) {
        return settleApplyQueryService.search(project, period, supplier, status, batch, onlyMyBiz);
    }

    @PostMapping("/settle/applies/return-preview")
    @Operation(summary = "商务退回预检", description = "复用 OA 商务退回预检核心服务, 零副作用; 返回逐项可退性、BT 连带展开、快照匹配与沟通确认缺口; 全部可退 SUCCESS, 否则 NEEDS_INPUT AI-0019")
    public AiResult<SettleBizReturnPreviewView> settleReturnPreview(
            @RequestBody SettleBizReturnRequest req) {
        return settleBizReturnService.preview(req);
    }

    @PostMapping("/settle/applies/return-batch")
    @Operation(summary = "商务退回批量执行", description = "明确单号清单 + 每单 expectedStatus/expectedVersion 快照 + 必填 Idempotency-Key; 同键同体重放, 快照漂移安全跳过, 逐单元部分成功")
    public ResponseEntity<String> settleReturnBatch(
            @RequestHeader(value = AiConstants.IDEMPOTENCY_HEADER, required = false) String idemKey,
            @RequestBody SettleBizReturnRequest req, HttpServletResponse response) {
        AiSettleBizReturnService.BatchResult result = settleBizReturnService.returnBatch(idemKey, req);
        response.setHeader(WebConstants.TRACE_HEADER, result.traceId());
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(result.body());
    }

    @GetMapping("/operating/overview")
    @Operation(summary = "经营总览查询",
            description = "与 OA /api/operatingOverview 同口径/同读键/同范围/同脱敏; 统计期命中项目全期预估不逐月叠加")
    public AiResult<OperatingOverviewReadResult> operatingOverview(
            @RequestParam(required = false) String periodType,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String industry,
            @RequestParam(required = false) String owner,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String payer,
            @RequestParam(required = false) String asOf,
            @RequestParam(required = false) String accountingState) {
        return operatingService.overview(new OperatingBoardQuery(periodType, month, from, to,
                project, customer, industry, owner, supplier, payer, asOf, accountingState));
    }

    @GetMapping("/operating/summary")
    @Operation(summary = "经营总览四段汇总查询",
            description = "与 OA /api/operatingSummary 同口径/同读键/同范围/同脱敏; 预估/已确认/实际收付/待收待付并列")
    public AiResult<OperatingOverviewReadResult> operatingSummary(
            @RequestParam(required = false) String periodType,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String industry,
            @RequestParam(required = false) String owner,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String payer,
            @RequestParam(required = false) String asOf,
            @RequestParam(required = false) String accountingState) {
        return operatingService.summary(new OperatingBoardQuery(periodType, month, from, to,
                project, customer, industry, owner, supplier, payer, asOf, accountingState));
    }

    @GetMapping("/operating/analysis")
    @Operation(summary = "多维经营分析查询",
            description = "与 OA /api/operatingAnalysis 同口径/同读键/同范围/同脱敏; 视图/维度/趋势/异常/同比环比")
    public AiResult<OperatingAnalysisReadResult> operatingAnalysis(
            @RequestParam(required = false) String view,
            @RequestParam(required = false) String dimension,
            @RequestParam(required = false) String periodType,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String industry,
            @RequestParam(required = false) String owner,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String payer,
            @RequestParam(required = false) String asOf,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String accountingState) {
        return operatingService.analysis(view, dimension, sort,
                new OperatingBoardQuery(periodType, month, from, to, project, customer, industry,
                        owner, supplier, payer, asOf, accountingState));
    }

    @GetMapping("/operating/forecast")
    @Operation(summary = "项目全期预估与经营核算状态查询",
            description = "与 OA /api/projectForecast 同口径/同读键/同范围/同脱敏; 原始/剩余/最新预估、偏差与经营核算状态")
    public AiResult<ProjectForecastReadResult> operatingForecast(
            @RequestParam(required = false) String project) {
        return operatingService.forecast(project);
    }

    @GetMapping("/operating/detail")
    @Operation(summary = "经营来源单据下钻",
            description = "与 OA /api/reconcileLedgerDetail 同口径/同读键/同范围/同脱敏; 客户结算期/发票/回款/供应商申请结算单/流水/时间线")
    public AiResult<ReconcileLedgerDetailReadResult> operatingDetail(
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String month) {
        return operatingService.detail(project, month);
    }

    @PostMapping("/operating/confirm")
    @Operation(summary = "敏感金额确认护栏",
            description = "外部 Agent 不能代替有权人员保存即入账敏感金额 (客户结算/费用/付款确认等); 一律 403 AI-0018 并记拦截审计, 须在 OA 正式确认")
    public AiResult<Void> operatingConfirm(
            @RequestBody(required = false) AiOperatingConfirmRequest req) {
        return operatingService.rejectConfirm(req);
    }
}
