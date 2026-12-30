package com.jc.oa.settle.service;
import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.firstNonBlank;
import static com.jc.oa.common.base.OaTexts.hasText;
import com.jc.oa.fin.dto.FinMatchedTotalsView;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleApplyView;
import com.jc.oa.settle.dto.SettleBillLogView;
import com.jc.oa.settle.dto.SettleBillPaymentView;
import com.jc.oa.settle.dto.SettleBillRoundView;
import com.jc.oa.settle.dto.SettleBillView;
import com.jc.oa.settle.dto.SettleFileItemView;
import com.jc.oa.settle.dto.SettleLineView;
import com.jc.oa.settle.dto.SettlePayNoteLogView;
import com.jc.oa.settle.dto.SettleStepView;
import com.jc.oa.settle.dto.SettleUrgeLogView;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyStepEntity;
import com.jc.oa.settle.entity.SettleBillLogEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.entity.SettleUrgeLogEntity;
import com.jc.oa.settle.mapper.SettleRefMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.service.support.SettleLineViewSupport;
import com.jc.oa.project.service.ProjectNoQuery;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
/**
 * 结算读出参装配 (PR4-4.3 Map→DTO): 四键聚合行 record 的单一事实源 —— 逐键形状照契约 §1,
 * 与老 LinkedHashMap 版逐键一致 (键序=组件声明序)。批量链 (bootstrap 供数) 注解 View 直出
 * (FA2 面 5; urgeLogs 仍经 {@link OaJsonb#toMap} 对齐老 Map 形状); 写端点单行直接返回 record。
 * JSONB 直出条目 (payNoteLogs/stampFiles/invFiles) 经具名 record 转换, 历史行键形不变。
 */
@Component
@RequiredArgsConstructor
public class SettleViewAssembler {
    private final SettleRefMapper refMapper;
    private final SettleLookupService lookup;
    private final ProjectNoQuery projectNoQuery;
    private final SettleViewProjectSupport projector;
    /** 单行申请聚合 (契约 §1 逐键; steps/lines 由批量装载索引取; supplierName=B6 Q-C 显示格, 悬空回空串) */
    SettleApplyView applyView(SettleApplyEntity r, Map<Long, String> projs, Map<Long, String> sups,
            Map<Long, List<SettleStepView>> steps, Map<Long, List<SettleLineView>> lines,
            Set<Long> supWithAccount, Set<Long> supplierConfirmedIds) {
        SettleApplyView view = new SettleApplyView(r.getCode(), SettleMapping.minute(r.getCreatedAt()),
                OaTexts.text(r.getInitiatorName()), projectNoQuery.supNo(r.getSupplierId()),
                r.getSupplierId() == null ? EMPTY : sups.getOrDefault(r.getSupplierId(), EMPTY),
                r.getProjectId() == null ? EMPTY : projs.getOrDefault(r.getProjectId(), EMPTY),
                OaTexts.text(r.getPeriod()), OaTexts.text(r.getPayMonth()),
                OaTexts.text(r.getPayerName()), SettleMapping.wayText(r.getPayWay()),
                SettleMapping.stateText(r.getStatus()),
                r.getVersion() == null ? 1 : r.getVersion(), OaTexts.text(r.getRemark()),
                steps.getOrDefault(r.getId(), new ArrayList<>()),
                lines.getOrDefault(r.getId(), new ArrayList<>()),
                hasText(r.getBatchCode()) ? r.getBatchCode() : r.getCode(),
                r.getSupplierId() != null && supWithAccount.contains(r.getSupplierId()),
                applyAttachments(r),
                Integer.valueOf(SettleConstants.APPLY_STATUS_SUP).equals(r.getStatus())
                        && supplierConfirmedIds.contains(r.getId()));
        return projector.projectApply(view);
    }
    /** 当前版本已有供应商确认留痕的申请 id 集 (复用已装载 steps, 不加查询) */
    Set<Long> supplierConfirmedIds(List<SettleApplyEntity> rows, List<SettleApplyStepEntity> steps) {
        Set<Long> out = new HashSet<>();
        for (SettleApplyEntity r : rows) {
            int version = r.getVersion() == null ? 1 : r.getVersion();
            boolean confirmed = steps.stream().anyMatch(s -> r.getId().equals(s.getApplyId())
                    && Objects.equals(s.getVersion(), version)
                    && SettleConstants.NODE_SUP.equals(s.getNode())
                    && Integer.valueOf(2).equals(s.getAction()));
            if (confirmed) {
                out.add(r.getId());
            }
        }
        return out;
    }
    /** 申请附件: 供应商会话不下发 (2026-12-21 禁看刀), 内部角色原样七键 */
    private List<SettleFileItemView> applyAttachments(SettleApplyEntity r) {
        if (projector.supplierSession()) {
            return List.of();
        }
        return OaJsonb.readList(r.getAttachFiles(), SettleFileItemView.class);
    }
    /** 单行结算单聚合 (契约 §1 逐键; month=periods 首月, costNode 编码反查, JSONB 具名直出; supplierName=B6 Q-C;
     *  V319: paidAmount 直出 / unpaidAmount=amount-paid 派生 / payments 台账正序) */
    SettleBillView billView(SettleBillEntity r, Map<Long, String> sups, Map<Long, String> agrees,
            Map<Long, List<SettleBillLogView>> logs, FinMatchedTotalsView flowMatched,
Map<Long, List<SettleBillPaymentView>> payments, List<String> projectIds) {
        List<String> periods = OaJsonb.readStrList(r.getPeriods());
        SettleBillView view = new SettleBillView(r.getCode(), projectNoQuery.supNo(r.getSupplierId()),
                r.getSupplierId() == null ? EMPTY : sups.getOrDefault(r.getSupplierId(), EMPTY),
                OaTexts.text(r.getPayerName()),
                periods.isEmpty() ? OaTexts.text(r.getPayMonth()) : periods.get(0),
                OaTexts.text(r.getPayMonth()), SettleMapping.moneyOut(r.getAmount()),
                SettleMapping.billStateText(r.getStatus()),
                // 补单链读侧: ver (驳回/重传轮次) / rejectNote (退回·驳回意见) / supplement (补结算标)
                r.getVersion() == null ? 1 : r.getVersion(), OaTexts.text(r.getRejectNote()),
                Boolean.TRUE.equals(r.getIsSupplement()), SettleMapping.moneyOut(r.getAmountMid()),
                SettleMapping.moneyOut(r.getAmountEnd()), OaTexts.text(r.getBankSnapshot()),
                OaTexts.text(r.getAccountSnapshot()),
                new ArrayList<>(refMapper.billApplyCodes(r.getId())),
                SettleMapping.date(r.getCreatedAt() == null ? null : r.getCreatedAt().toLocalDate()),
                OaTexts.text(r.getGeneratedByName()), lookup.accountName(r.getGeneratedBy()),
                OaTexts.text(r.getBatchNote()), OaTexts.text(r.getPayNote()),
                // 审批账号: 结算单键上 acct 早被「收款账号」占了, 生成人的登录名另起 genAcct
                OaJsonb.readList(r.getPayNoteLogs(), SettlePayNoteLogView.class),
                SettleMapping.date(r.getCostAt()),
                r.getCostNodeId() == null ? EMPTY
                        : OaTexts.text(refMapper.expNodeCodeById(r.getCostNodeId())),
                // D16: 协议号展示与下载件同源 = 供应商档案当前值; 主档缺值回退单据快照
                firstNonBlank(agrees.get(r.getSupplierId()), r.getAgreementNo()), periods,
                OaJsonb.readList(r.getStampFiles(), SettleFileItemView.class),
                OaJsonb.readList(r.getInvFiles(), SettleFileItemView.class),
                logs.getOrDefault(r.getId(), new ArrayList<>()),
SettleMapping.moneyOut(flowMatched.of(r.getCode())),
                SettleMapping.moneyOut(r.getPaidAmount()),
                SettleMapping.moneyOut(OaTexts.nvl(r.getAmount()).subtract(OaTexts.nvl(r.getPaidAmount()))),
                payments.getOrDefault(r.getId(), new ArrayList<>()),
                roundsOf(r), projectIds);
        return projector.projectBill(view);
    }
    /** 轮次归档 JSONB 直出 (缺键/空 → 空表) */
    private static List<SettleBillRoundView> roundsOf(SettleBillEntity r) {
        return OaJsonb.readList(r.getRounds(), SettleBillRoundView.class);
    }
    /** 明细 stage 载体一次装载 (sys_field_data data={"stage":"标注"}; 无载体 → ""; 原 SettleQueryService.loadStages) */
    Map<Long, String> loadStages() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (SettleRefMapper.CarrierRef row : refMapper.loadAll()) {
            if (row.bid() == null) {
                continue;
            }
            for (Object value : OaJsonb.readMap(row.data()).values()) {
                if (value != null && !value.toString().isBlank()) {
                    out.putIfAbsent(row.bid(), value.toString());
                }
            }
        }
        return out;
    }
    /** 单行催办聚合 (: channels 出数组、note 出弹窗里那句说明, 与前端 UrgeLog 逐键同形) */
    SettleUrgeLogView urgeView(SettleUrgeLogEntity r) {
        return new SettleUrgeLogView(OaTexts.text(r.getTarget()), OaTexts.text(r.getMonth()),
                OaTexts.text(r.getOperatorName()), SettleMapping.minute(r.getCreatedAt()),
                new ArrayList<>(OaJsonb.readStrList(r.getChannels())), OaTexts.text(r.getNote()));
    }
    /** steps 批量装载 (时间正序 = id ASC; ok=action!=3; acct=created_by 反查登录名 ·) */
    Map<Long, List<SettleStepView>> loadSteps(List<SettleApplyStepEntity> rows,
            Map<Long, String> accts) {
        Map<Long, List<SettleStepView>> out = new LinkedHashMap<>();
        for (SettleApplyStepEntity s : rows) {
            SettleStepView item = new SettleStepView(OaTexts.text(s.getNode()),
                    s.getAction() == null || s.getAction() != 3, OaTexts.text(s.getOperatorName()),
                    SettleLookupService.acctOf(accts, s.getCreatedBy()),
                    SettleMapping.ROLE_BY_NODE.getOrDefault(OaTexts.text(s.getNode()), EMPTY),
                    SettleMapping.minute(s.getCreatedAt()), OaTexts.text(s.getComment()));
            out.computeIfAbsent(s.getApplyId(), k -> new ArrayList<>()).add(item);
        }
        return out;
    }
    /** lines 批量装载 (price null = 待定价 → price/amount 出 "", 契约 §1; stage 走 sys_field_data 载体) */
    Map<Long, List<SettleLineView>> loadLines(List<SettleApplyLineEntity> rows, Map<Long, String> stages,
            Map<Long, com.jc.oa.settle.dto.SettleCustomerSideView> sides) {
        Map<Long, List<SettleLineView>> out = new LinkedHashMap<>();
        for (SettleApplyLineEntity line : rows) {
            com.jc.oa.settle.dto.SettleCustomerSideView side = sides == null ? null : sides.get(line.getId());
            out.computeIfAbsent(line.getApplyId(), k -> new ArrayList<>())
                    .add(SettleLineViewSupport.of(line, stages, side));
        }
        return out;
    }
    /** 结算单留痕批量装载 (时间正序 = id ASC; acct = created_by 反查登录名,) */
    Map<Long, List<SettleBillLogView>> loadBillLogs(List<SettleBillLogEntity> rows,
            Map<Long, String> accts) {
        Map<Long, List<SettleBillLogView>> out = new LinkedHashMap<>();
        for (SettleBillLogEntity g : rows) {
            SettleBillLogView item = new SettleBillLogView(SettleMapping.minute(g.getCreatedAt()),
                    OaTexts.text(g.getAction()), OaTexts.text(g.getOperatorName()),
                    SettleLookupService.acctOf(accts, g.getCreatedBy()), OaTexts.text(g.getDetail()));
            out.computeIfAbsent(g.getBillId(), k -> new ArrayList<>()).add(item);
        }
        return out;
    }
    /** 付款登记台账批量装载 (时间正序 = id ASC; date=付款业务日, at=登记时刻; reversed=原登记行已被冲) */
    Map<Long, List<SettleBillPaymentView>> loadBillPayments(List<SettleBillPaymentEntity> rows) {
        Set<Long> reversedIds = rows.stream().map(SettleBillPaymentEntity::getReversedPaymentId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, List<SettleBillPaymentView>> out = new LinkedHashMap<>();
        for (SettleBillPaymentEntity p : rows) {
            SettleBillPaymentView item = new SettleBillPaymentView(p.getId(), SettleMapping.date(p.getPayDate()),
                    SettleMapping.moneyOut(p.getAmount()), OaTexts.text(p.getNote()),
                    OaTexts.text(p.getOperatorName()), SettleMapping.minute(p.getCreatedAt()),
                    reversedIds.contains(p.getId()), p.getReversedPaymentId());
            out.computeIfAbsent(p.getBillId(), k -> new ArrayList<>()).add(item);
        }
        return out;
    }
}
