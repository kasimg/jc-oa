package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.fin.dto.FinMatchedTotalsView;
import com.jc.oa.fin.service.FinFlowMatchQuery;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleApplyView;
import com.jc.oa.settle.dto.SettleBillLogView;
import com.jc.oa.settle.dto.SettleBillPaymentView;
import com.jc.oa.settle.dto.SettleBillView;
import com.jc.oa.settle.dto.SettleLineView;
import com.jc.oa.settle.dto.SettleMyTaskView;
import com.jc.oa.settle.dto.SettleMyTasksView;
import com.jc.oa.settle.dto.SettleStepView;
import com.jc.oa.settle.dto.SettleUrgeLogView;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyStepEntity;
import com.jc.oa.settle.entity.SettleBillLogEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.entity.SettleUrgeLogEntity;
import com.jc.oa.settle.mapper.SettleApplyLineMapper;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleApplyStepMapper;
import com.jc.oa.settle.mapper.SettleBillLogMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapper.SettleBillPaymentMapper;
import com.jc.oa.settle.mapper.SettleUrgeLogMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.handler.OaJsonb;

/**
 * 结算读服务 —— bootstrap tables.settleApplies / settlePermits / settleBills / urgeLogs
 * 四键的唯一生产者 (契约 §1; B6 起读端点 GET /api/<键> 与聚合 contributor 两口一源)。
 * 组装规则 (严格照契约 §1): applies 按 code DESC、id=code 直出、
 * sup=S-00xx (D-sup 口径, 与 mock S001 的差异属既定预期)、supplierName=供应商显示名 (B6 Q-C
 * 显示格, 悬空回空串)、proj=项目 code 反查、state 中文照 SETTLE_FLOW+已回退、steps 时间正序
 * (role 由 node 现算, 表无 role 列)、lines price null → price/amount 出 "" (待定价语义)、
 * stage 走 sys_field_data 载体 (自查结论见 loadStages); permits 按 id DESC (code 由
 * supplier×period 现算, V15 无 code 列); bills 按 genAt (created_at) DESC、supplierName 同上、
 * month=periods 首月、costAt DATE→"" 归一; urgeLogs 按 at DESC、channel = channels join " / "。
 * urgeLogs 行保持 Map 形 (B9b 复核维持, 聚合 toMap 桥已随聚合退役、端点轨唯一): ScopeRules.selfNarrowed
 * 对该键行谓词吃 row.get("pm") 仅 Map 行, record 化要动窄化链公共代码, 与 B5 custMap 不同款
 * (彼处供应商不在 self 白名单)。
 * 跨域名字反查 (项目 code / 审批账号 / 供应商显示名) 收在 {@link SettleLookupService};record 装配收在 {@link SettleViewAssembler}。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleQueryService {
    private final SettleApplyMapper applyMapper;
    private final SettleApplyLineMapper lineMapper;
    private final SettleApplyStepMapper stepMapper;
    private final SettleBillMapper billMapper;
    private final SettleBillLogMapper billLogMapper;
    private final SettleBillPaymentMapper billPaymentMapper;
    private final SettleUrgeLogMapper urgeMapper;
    private final SettleLookupService lookup;
    private final SettleViewAssembler assembler;
    private final FinFlowMatchQuery flowMatchQuery;
    private final SettleBizApproveGate bizGate;
    private final RoleViewSource roleViews;
    private final SettleApplyCustomerSideQuery customerSideQuery;
    // ---------- 键 1: settleApplies ----------
    /** 聚合/端点共用: 全量申请聚合行 (注解 View 直出, FA2 面 5), code DESC (契约 §1 排序, 新单在前) */
    public List<SettleApplyView> applies() {
        return viewsOf(applyRows());
    }
    /** 全量申请实体行, code DESC (新读口 mySettleApplies 与 applies 同源, 装配走 viewsOf) */
    List<SettleApplyEntity> applyRows() {
        return applyMapper.selectList(Wrappers.<SettleApplyEntity>lambdaQuery()
                .orderByDesc(SettleApplyEntity::getCode));
    }
    /** 实体行 → 聚合行 (端点与新读口同一套装配; 空入参回可变空表, 与原 applies 同形) */
    List<SettleApplyView> viewsOf(List<SettleApplyEntity> rows) {
        if (rows.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, String> projs = lookup.projectCodes();
        Map<Long, String> sups = lookup.supplierNames();
        List<Long> ids = rows.stream().map(SettleApplyEntity::getId).toList();
        List<SettleApplyStepEntity> stepRows = stepRows(ids);
        Map<Long, List<SettleStepView>> steps = assembler.loadSteps(stepRows, lookup.accounts());
        List<SettleApplyLineEntity> lineEntities = lineRows(ids);
        Map<Long, List<SettleLineView>> lines = assembler.loadLines(lineEntities,
                assembler.loadStages(), customerSides(rows, lineEntities));
        Set<Long> supWithAccount = lookup.supplierIdsWithAccount();
        Set<Long> supplierConfirmedIds = assembler.supplierConfirmedIds(rows, stepRows);
        return rows.stream().map(r -> assembler.applyView(r, projs, sups, steps, lines, supWithAccount, supplierConfirmedIds)).collect(Collectors.toList());
    }
    /** 写端点返回体: 与 applies 同套装配的单行版 (前端「重注该行」用)。缺行抛 STL-0001
     */
    public SettleApplyView applyRowOf(long id) {
        SettleApplyEntity row = requireRow(applyMapper.selectById(id));
        List<SettleApplyStepEntity> stepRows = stepRows(List.of(id));
        List<SettleApplyLineEntity> lineEntities = lineRows(List.of(id));
        return assembler.applyView(row, lookup.projectCodes(), lookup.supplierNames(),
                assembler.loadSteps(stepRows, lookup.accounts()),
                assembler.loadLines(lineEntities, assembler.loadStages(),
                        customerSides(List.of(row), lineEntities)),
                lookup.supplierIdsWithAccount(), assembler.supplierConfirmedIds(List.of(row), stepRows));
    }
    /** 商务视角客户侧快照: 仅管理员/该项目商务负责人可见; PM/供应商无键 (响应不含客户字段) */
    private Map<Long, com.jc.oa.settle.dto.SettleCustomerSideView> customerSides(
            List<SettleApplyEntity> rows, List<SettleApplyLineEntity> lines) {
        return customerSideQuery.forRows(rows, lines, roleViews.current());
    }
    // ---------- 键 3: settleBills ----------
    /** 聚合/端点共用: 全量结算单聚合行 (注解 View 直出, FA2 面 5), genAt DESC (契约 §1 排序) */
    public List<SettleBillView> bills() {
        List<SettleBillEntity> rows = billMapper.selectList(Wrappers.<SettleBillEntity>lambdaQuery()
                .orderByDesc(SettleBillEntity::getCreatedAt));
        if (rows.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, String> sups = lookup.supplierNames();
        Map<Long, List<SettleBillLogView>> logs =
                assembler.loadBillLogs(billLogRows(rows.stream().map(SettleBillEntity::getId).toList()),
                        lookup.accounts());
        // flowMatched 一批一取 (fin 域窄窗口, 看板后台化 2026-11-07; 支出归集行前端优先吃它)
        FinMatchedTotalsView flowMatched =
                flowMatchQuery.matchedTotalsByDoc(rows.stream().map(SettleBillEntity::getCode).toList());
Map<Long, List<SettleBillPaymentView>> payments =
                assembler.loadBillPayments(billPaymentRows(rows.stream().map(SettleBillEntity::getId).toList()));
        Map<Long, List<String>> projectIds = lookup.billProjectCodes();
        List<com.jc.oa.settle.mapper.SettleRefMapper.DefAcct> supAccounts = lookup.supplierAccounts();
        return rows.stream().map(r -> assembler.billView(r, sups, logs, flowMatched, payments,
                projectIds.getOrDefault(r.getId(), List.of()), supAccounts)).collect(Collectors.toList());
    }

    /** 在册账号 id 集 (mySettleApplies mine 签兜底判据: created_by 查不到账号时回落姓名) */
    Set<Long> accountIds() {
        return lookup.accounts().keySet();
    }

    /** 写端点返回体: 单行结算单聚合 (缺行抛 STL-0001, 同 applyRowOf 拒写语义) */
    public SettleBillView billRowOf(long id) {
        SettleBillEntity row = requireRow(billMapper.selectById(id));
        Map<Long, List<String>> projectIds = lookup.billProjectCodes();
        return assembler.billView(row, lookup.supplierNames(),
                assembler.loadBillLogs(billLogRows(List.of(id)), lookup.accounts()),
                flowMatchQuery.matchedTotalsByDoc(List.of(row.getCode())),
                assembler.loadBillPayments(billPaymentRows(List.of(id))),
                projectIds.getOrDefault(row.getId(), List.of()), lookup.supplierAccounts());
    }

    // ---------- 键 4: urgeLogs ----------

    /** bootstrap 用: 全量催办行, at DESC (契约 §1 排序) */
    public List<Map<String, Object>> urgeLogs() {
        return urgeMapper.selectList(Wrappers.<SettleUrgeLogEntity>lambdaQuery()
                        .orderByDesc(SettleUrgeLogEntity::getCreatedAt))
                .stream().map(r -> OaJsonb.toMap(assembler.urgeView(r))).collect(Collectors.toList());
    }

    /** 写端点返回体: 单行催办聚合 (缺行抛 STL-0001, 同 applyRowOf 拒写语义) */
    public SettleUrgeLogView urgeRowOf(long id) {
        return assembler.urgeView(requireRow(urgeMapper.selectById(id)));
    }

    /** 四个单行访问器共用守卫: 缺行抛 STL-0001 (empty-as-404 已废) */
    private static <T> T requireRow(T row) {
        return SettleErrorCode.NOT_FOUND.require(row);
    }

    /** steps 查询 (时间正序 = id ASC), 装配在 assembler */
    private List<SettleApplyStepEntity> stepRows(List<Long> ids) {
        return stepMapper.selectList(Wrappers.<SettleApplyStepEntity>lambdaQuery()
                .in(SettleApplyStepEntity::getApplyId, ids).orderByAsc(SettleApplyStepEntity::getId));
    }

    /** lines 查询 (时间正序 = id ASC), 装配在 assembler */
    /** 批量申请明细行 (客户结算月份列表等只读汇总共用) */
    List<SettleApplyLineEntity> linesOfApplies(List<Long> ids) {
        return ids.isEmpty() ? List.of() : lineRows(ids);
    }

    private List<SettleApplyLineEntity> lineRows(List<Long> ids) {
        return lineMapper.selectList(Wrappers.<SettleApplyLineEntity>lambdaQuery()
                .in(SettleApplyLineEntity::getApplyId, ids).orderByAsc(SettleApplyLineEntity::getId));
    }

    /** 结算单留痕查询 (时间正序 = id ASC), 装配在 assembler */
    private List<SettleBillLogEntity> billLogRows(List<Long> ids) {
        return billLogMapper.selectList(Wrappers.<SettleBillLogEntity>lambdaQuery()
                .in(SettleBillLogEntity::getBillId, ids).orderByAsc(SettleBillLogEntity::getId));
    }

/** 付款登记台账查询 (登记正序 = id ASC), 装配在 assembler */
    private List<SettleBillPaymentEntity> billPaymentRows(List<Long> ids) {
        return billPaymentMapper.selectList(Wrappers.<SettleBillPaymentEntity>lambdaQuery()
                .in(SettleBillPaymentEntity::getBillId, ids).orderByAsc(SettleBillPaymentEntity::getId));
    }

    // ---------- 移动端待办 (GET /api/settle/my-tasks) ----------

    /**
     * 按人待办两桶: pending = 链上 1/3/4 号位按行级资格 (商务走 {@link SettleBizApproveGate}
     * 同源名单, 总经办/财务走权限点; 2 待供应商不出 app —— 供应商环节一律 PC/门户),
     * mine = 发起人本人 (SettleMapping.isInitiator 同源: 账号 id 优先, created_by 为空的历史行
     * 才回落发起人姓名快照; 同名不同账号不串)。
     * actions 由服务端按 状态×资格 下发原生动作, app 直发按钮不自行推导;
     * 写闸仍以 @RequiresPoint 为准, actions 只是展示面。同一行可两桶同现, actions 各自独立。
     * 量级假设: 内部 OA 结算在途单个位~十位数, 待商务行逐项目问名单可接受。
     */
    public SettleMyTasksView myTasks() {
        RoleView me = roleViews.current();
        boolean admin = PermissionConstants.ADMIN.equals(me.base());
        List<SettleApplyEntity> rows = applyMapper.selectList(Wrappers.<SettleApplyEntity>lambdaQuery()
                .orderByDesc(SettleApplyEntity::getCode));
        Set<Long> myBizProjects = bizProjectsOf(rows, me.nickname(), admin);
        Long actorId = ActorUtils.idOrNull();
        String meName = SettleSession.currentName();
        List<SettleMyTaskView> pending = new ArrayList<>();
        List<SettleMyTaskView> mine = new ArrayList<>();
        for (SettleApplyEntity row : rows) {
            List<String> approveActions = approveActionsOf(row, me, myBizProjects, admin);
            if (!approveActions.isEmpty()) {
                pending.add(taskOf(row, approveActions));
            }
            if (SettleMapping.isInitiator(row, actorId, meName)) {
                mine.add(taskOf(row, mineActionsOf(row)));
            }
        }
        return new SettleMyTasksView(pending, mine);
    }

    /** 审批动作: 我具备该节点资格的行给 pass (+reject 按驳回点), 其余行空 = 不进 pending (myApplies 复用同源资格) */
    List<String> approveActionsOf(SettleApplyEntity row, RoleView me,
            Set<Long> myBizProjects, boolean admin) {
        if (!SettleConstants.MY_PENDING_STATUS.contains(row.getStatus())) {
            return List.of();
        }
        SettleApprovalNodeRules.Kind kind = SettleApprovalNodeRules.kindOf(row.getStatus());
        boolean qualified = switch (kind) {
            case BIZ -> admin || myBizProjects.contains(row.getProjectId());
            case GM, FIN -> SettleApprovalNodeRules.holdsApprovePoint(me, kind);
            default -> false;
        };
        if (!qualified) {
            return List.of();
        }
        List<String> actions = new ArrayList<>();
        actions.add(SettleConstants.ACTION_PASS);
        if (me.points().contains(SettleConstants.REJECT_POINT)) {
            actions.add(SettleConstants.ACTION_REJECT);
        }
        return actions;
    }

    /** 发起人动作: 草稿可提交, 已回退可重提, 待商务审批可撤回, 其余无动作 */
    private List<String> mineActionsOf(SettleApplyEntity row) {
        return switch (row.getStatus()) {
            case 0 -> List.of(SettleConstants.ACTION_DRAFT_SUBMIT);
            case 6 -> List.of(SettleConstants.ACTION_RESUBMIT);
            case 1 -> List.of(SettleConstants.ACTION_WITHDRAW);
            default -> List.of();
        };
    }

    /** 我具备商务资格的项目集 (status=1 行的项目一次批量问名单; admin 全收, 与审批闸同款豁免; myApplies 复用) */
    Set<Long> bizProjectsOf(List<SettleApplyEntity> rows, String nickname, boolean admin) {
        Set<Long> ids = new LinkedHashSet<>();
        for (SettleApplyEntity r : rows) {
            if (Integer.valueOf(SettleConstants.APPLY_STATUS_BIZ).equals(r.getStatus()) && r.getProjectId() != null) {
                ids.add(r.getProjectId());
            }
        }
        Map<Long, Set<String>> owners = admin ? Map.of() : bizGate.bizOwnersOf(ids);
        return admin ? ids : ids.stream().filter(id -> owners.getOrDefault(id, Set.of()).contains(nickname))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private SettleMyTaskView taskOf(SettleApplyEntity row, List<String> actions) {
        return new SettleMyTaskView(row.getCode(), SettleMapping.minute(row.getCreatedAt()), row.getProjectId(),
                row.getProjectName(),
                OaTexts.text(row.getSupplierName()), row.getPeriod(), row.getAmountTotal(),
                row.getStatus(), SettleMapping.stateText(row.getStatus()), row.getVersion(),
                actions, SettleConstants.TASK_TYPE_SETTLE, SettleConstants.TASK_TYPE_TEXT_SETTLE);
    }
}
