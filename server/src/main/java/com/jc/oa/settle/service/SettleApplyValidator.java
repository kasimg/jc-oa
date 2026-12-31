package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.trim;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.SupplierScopeSource;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleAttachRequest;
import com.jc.oa.settle.dto.SettleCreateRequest;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyStepEntity;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleApplyStepMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.service.support.SettleLineGate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

/** 结算申请状态机规则闸: 态位/驳回备注/撤回本人/节点身份/行级范围/create 前置值域。 */
@Component
@RequiredArgsConstructor
public class SettleApplyValidator {

    private final SettleProjectRefMapper projectMapper;
    private final RoleViewSource roleViews;
    private final SupplierScopeSource supplierScope;
    private final SettleApplyMapper applyMapper;
    private final SettleApplyStepMapper stepMapper;
    private final SettleDraftGuard draftGuard;
    private final SettleTabScopeSupport tabScope;

    /** 锁锚行所属整批 (batch_code 空则自身单号): for update 按 id 序锁全批, status/version 须唯一。 */
    public List<SettleApplyEntity> lockBatch(String code) {
        SettleApplyEntity anchor = applyByCode(code);
        LambdaQueryWrapper<SettleApplyEntity> query = Wrappers.<SettleApplyEntity>lambdaQuery();
        String batch = trim(anchor.getBatchCode());
        if (hasText(batch)) {
            query.eq(SettleApplyEntity::getBatchCode, batch);
        } else {
            query.eq(SettleApplyEntity::getCode, anchor.getCode());
        }
        List<SettleApplyEntity> rows = applyMapper.selectList(query
                .orderByAsc(SettleApplyEntity::getId).last(OaConstants.SQL_FOR_UPDATE));
        requireUniform(rows);
        return rows;
    }

    /** ids 各自解析成批后取并集 (按 id 序 for update 锁行、去重); 每批各自 status/version 唯一 */
    public List<SettleApplyEntity> lockBatches(List<String> ids) {
        List<SettleApplyEntity> anchors = batchIds(ids).stream().map(this::applyByCode).toList();
        List<String> batchKeys = anchors.stream().map(a -> trim(a.getBatchCode()))
                .filter(k -> hasText(k)).distinct().toList();
        List<String> singleCodes = anchors.stream().filter(a -> !hasText(a.getBatchCode()))
                .map(SettleApplyEntity::getCode).distinct().toList();
        LambdaQueryWrapper<SettleApplyEntity> query = Wrappers.<SettleApplyEntity>lambdaQuery();
        if (!batchKeys.isEmpty() && !singleCodes.isEmpty()) {
            query.and(w -> w.in(SettleApplyEntity::getBatchCode, batchKeys)
                    .or().in(SettleApplyEntity::getCode, singleCodes));
        } else if (!batchKeys.isEmpty()) {
            query.in(SettleApplyEntity::getBatchCode, batchKeys);
        } else {
            query.in(SettleApplyEntity::getCode, singleCodes);
        }
        List<SettleApplyEntity> rows = applyMapper.selectList(query.orderByAsc(SettleApplyEntity::getId).last(OaConstants.SQL_FOR_UPDATE));
        requireUniformByBatch(rows);
        return rows;
    }

    /** 当前版本是否已有供应商确认留痕 (同版本重复确认幂等) */
    public boolean hasSupplierConfirmation(Long applyId, Integer version) {
        return stepMapper.selectCount(Wrappers.<SettleApplyStepEntity>lambdaQuery()
                .eq(SettleApplyStepEntity::getApplyId, applyId)
                .eq(SettleApplyStepEntity::getVersion, version)
                .eq(SettleApplyStepEntity::getNode, SettleConstants.NODE_SUP)
                .eq(SettleApplyStepEntity::getAction, 2)) > 0;
    }

    /** 批内当前版本已有供应商确认留痕的行数 (同版本重复留痕只算一行) */
    public long countSupplierConfirmed(List<Long> applyIds, Integer version) {
        List<SettleApplyStepEntity> steps = stepMapper.selectList(
                Wrappers.<SettleApplyStepEntity>lambdaQuery()
                        .in(SettleApplyStepEntity::getApplyId, applyIds)
                        .eq(SettleApplyStepEntity::getVersion, version)
                        .eq(SettleApplyStepEntity::getNode, SettleConstants.NODE_SUP)
                        .eq(SettleApplyStepEntity::getAction, 2));
        return steps.stream().map(SettleApplyStepEntity::getApplyId).distinct().count();
    }

    private SettleApplyEntity applyByCode(String code) {
        SettleApplyEntity row = !hasText(code) ? null : applyMapper.selectOne(
                Wrappers.<SettleApplyEntity>lambdaQuery()
                        .and(w -> w.eq(SettleApplyEntity::getCode, trim(code))
                                .or().eq(SettleApplyEntity::getBatchCode, trim(code)))
                        .last(OaConstants.SQL_LIMIT_ONE));
        return SettleErrorCode.NOT_FOUND.require(row);
    }

    private void requireUniformByBatch(List<SettleApplyEntity> rows) {
        if (rows.isEmpty()) {
            throw SettleErrorCode.NOT_FOUND.of();
        }
        Map<String, List<SettleApplyEntity>> groups = new LinkedHashMap<>();
        for (SettleApplyEntity row : rows) {
            groups.computeIfAbsent(hasText(row.getBatchCode()) ? trim(row.getBatchCode()) : row.getCode(),
                    k -> new ArrayList<>()).add(row);
        }
        groups.values().forEach(this::requireUniform);
    }

    private void requireUniform(List<SettleApplyEntity> rows) {
        if (rows.isEmpty()) {
            throw SettleErrorCode.NOT_FOUND.of();
        }
        SettleApplyEntity first = rows.get(0);
        boolean same = rows.stream().allMatch(r -> Objects.equals(r.getStatus(), first.getStatus())
                && Objects.equals(r.getVersion(), first.getVersion()));
        if (!same) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }

    /** 草稿提交态闸: 仅草稿 (APPLY_STATUS_DRAFT) 可提交 (STL-0002) */
    public void checkDraftState(SettleApplyEntity current) {
        if (!Integer.valueOf(SettleConstants.APPLY_STATUS_DRAFT).equals(current.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }

    /** 链上态闸 (通过/驳回共用): NODE_ROLE 无该态映射 = 非链上态 (STL-0002) */
    public void checkOnChainState(String[] nodeRole) {
        if (nodeRole == null) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }

    /** 重提态闸: 已回退 (APPLY_STATUS_RETURNED) 或草稿 (APPLY_STATUS_DRAFT) 可重提 (STL-0002) */
    public void checkResubmitState(SettleApplyEntity current) {
        if (!Integer.valueOf(SettleConstants.APPLY_STATUS_RETURNED).equals(current.getStatus())
                && !Integer.valueOf(SettleConstants.APPLY_STATUS_DRAFT).equals(current.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }

    /** 草稿本人闸 (ADR-0022): 委托 {@link SettleDraftGuard#requireOwner} */
    public void checkDraftOwner(SettleApplyEntity current) {
        draftGuard.requireOwner(current);
    }

    /** 撤回闸: 仅待商务审批 (APPLY_STATUS_BIZ), 且发起人本人 (非本人=STL-0001 白名单方向;
     *  本人判据 = {@link SettleMapping#isInitiator} 账号 id 优先, 同名不同账号不再可撤) */
    public void checkWithdrawable(SettleApplyEntity current) {
        if (!Integer.valueOf(SettleConstants.APPLY_STATUS_BIZ).equals(current.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
        if (!SettleMapping.isInitiator(current, SettleSession.currentId(), SettleSession.currentName())) {
            throw SettleErrorCode.NOT_FOUND.of();
        }
    }

    /** 驳回备注必填闸 (STL-0003) */
    public void checkRejectNote(String note) {
        if (trim(note).isEmpty()) {
            throw SettleErrorCode.REJECT_NOTE_REQUIRED.of();
        }
    }

    /** 附件归一+校验 (V309 /create /create-batch /resubmit): null → 空表; 条数 > ATTACH_MAX
     *  或任一项 path 空白 → STL-0005 */
    public List<SettleAttachRequest> attachments(List<SettleAttachRequest> items) {
        List<SettleAttachRequest> out = items == null ? new ArrayList<>() : items;
        if (out.size() > SettleConstants.ATTACH_MAX) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        for (SettleAttachRequest item : out) {
            if (item == null || !hasText(trim(item.path()))) {
                throw SettleErrorCode.FORM_INVALID.of();
            }
        }
        return out;
    }

    /** 批量发起非空闸 (V236 /create-batch): 空批 STL-0005; 同批须同一项目 STL-0048;
     *  批内同供应商重复 STL-0033 */
    public void checkBatchItems(List<SettleCreateRequest> items) {
        if (CollectionUtils.isEmpty(items)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        String project = trim(items.get(0).proj());
        List<String> sups = new ArrayList<>();
        for (SettleCreateRequest item : items) {
            if (!project.equals(trim(item.proj()))) {
                throw SettleErrorCode.BATCH_CROSS_PROJECT.of();
            }
            String sup = trim(item.sup());
            if (!hasText(sup)) {
                continue;
            }
            if (sups.contains(sup)) {
                throw SettleErrorCode.BATCH_SUP_DUP.of();
            }
            sups.add(sup);
        }
    }

    /** 批量单号集归一 (V236 三枚 ids 端点共用): 去空白/去重保序; 归一后为空 STL-0005 */
    public List<String> batchIds(List<String> ids) {
        List<String> out = SettleMapping.safe(ids).stream()
                .map(id -> trim(id)).filter(id -> hasText(id)).distinct().toList();
        if (out.isEmpty()) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return out;
    }

    /** 行级范围闸 (写链共用): 与读链同源校验 settle.record.all ∪ 项目页签权限点业务关系; 不可见=STL-0001 */
    public void checkTouchableProject(Long projectId) {
        if (projectId == null) {
            return;
        }
        SettleProjectRefMapper.BizRef project = projectMapper.byId(projectId);
        if (!tabScope.canTouchProject(project == null ? null : project.projectPeople())) {
            throw SettleErrorCode.NOT_FOUND.of();
        }
    }

    /** 节点身份闸 (D2): 一格一身份; admin 基线豁免; 驳回不设闸。 */
    public void checkNodeIdentity(SettleApplyEntity current) {
        if (PermissionConstants.ADMIN.equals(roleViews.current().base())) {
            return;
        }
        // 供应商会话先对单归属 (2026-11-01 P2 装死): 非本人供应商的单 STL-0001 不揭示存在性 ——
        // 原路径落到 STL-0014/0019 会点名项目商务负责人或节点, 构成单号存在性预言机 (四域测试 §3②)。
        // 内部账号 (解析不出供应商档案) 不拦 —— 商务负责人/总经办/财务靠后置逐格闸说话。
        Long ownSupId = SettleMapping.supIdValue(supplierScope.sidCodeOf(SettleSession.currentId()));
        if (ownSupId != null && !ownSupId.equals(current.getSupplierId())) {
            throw SettleErrorCode.NOT_FOUND.of();
        }
        SettleApprovalNodeRules.Kind kind = SettleApprovalNodeRules.kindOf(current.getStatus());
        boolean holds = switch (kind) {
            case SUPPLIER -> current.getSupplierId() != null && current.getSupplierId().equals(ownSupId);
            case GM, FIN -> SettleApprovalNodeRules.holdsApprovePoint(roleViews.current(), kind);
            default -> true;
        };
        if (!holds) {
            throw SettleErrorCode.NODE_IDENTITY.of(SettleApprovalNodeRules.nodeName(current.getStatus()));
        }
    }

    /** create 前置值域闸: 必填 (含打款公司, 草稿同拦 2026-12-17)/付款月不早于归属月/行级数量
     *  (STL-0023 负数草稿同过 / STL-0024 至少一行>0 仅提交拦)/项目存在/行级范围; 返回解析出的项目 */
    public SettleProjectRefMapper.PrjRef checkCreate(SettleCreateRequest req) {
        String period = trim(req.month());
        String payMonth = trim(req.payMonth());
        if (!hasText(req.proj()) || req.sup() == null || !hasText(period) || !hasText(payMonth)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        if (!SettleMapping.monthOk(period) || !SettleMapping.monthOk(payMonth)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        if (!SettleMapping.payMonthOk(period, payMonth)) {
            throw SettleErrorCode.PAY_MONTH_EARLIER.of();
        }
        if (trim(req.payer()).isEmpty()) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        boolean hasPositive = SettleLineGate.linesOk(req.lines());
        if (!Boolean.TRUE.equals(req.asDraft()) && !hasPositive) {
            throw SettleErrorCode.LINE_QTY_ALL_ZERO.of();
        }
        if (!Boolean.TRUE.equals(req.asDraft())) {
            SettleLineGate.requirePositiveLinesPriced(req.lines());
        }
        SettleProjectRefMapper.PrjRef project = projectMapper.byCode(trim(req.proj()));
        if (project == null || project.pid() == null) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        // 行级范围闸 : 与读链同源校验 settle.record.all ∪ 项目页签权限点业务关系; 不可见 = STL-0001
        if (!tabScope.canTouchProject(project.projectPeople())) {
            throw SettleErrorCode.NOT_FOUND.of();
        }
        attachments(req.attachments());
        return project;
    }
}
