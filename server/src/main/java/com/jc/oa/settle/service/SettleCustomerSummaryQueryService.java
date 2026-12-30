package com.jc.oa.settle.service;

import com.jc.oa.settle.service.support.SettleCustomerSummarySupport.GroupRow;
import com.jc.oa.settle.service.support.SettleCustomerSummarySupport.StageAcc;
import com.jc.oa.settle.service.support.SettleCustomerSummarySupport.StageRow;
import com.jc.oa.settle.service.support.SettleCustomerSummarySupport.Tree;
import static com.jc.oa.settle.service.support.SettleCustomerSummarySupport.customerTotal;
import static com.jc.oa.settle.service.support.SettleCustomerSummarySupport.pendingTotal;
import static com.jc.oa.settle.service.support.SettleCustomerSummarySupport.pendingTotalAll;
import static com.jc.oa.settle.service.support.SettleCustomerSummarySupport.supplierTotal;
import static com.jc.oa.settle.service.support.SettleCustomerSummarySupport.supplierTotalAll;
import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.service.ProjectNoQuery;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleBizSummaryView;
import com.jc.oa.settle.dto.SettleProjectSummaryView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleApplyLineMapper;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleCustomerLineMapper;
import com.jc.oa.settle.mapper.SettleCustomerMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 结算聚合树服务 (项目 → 客户环节 → 执行环节): 一份装配供 PM/商务两个读口复用。
 * 统一口径 (ADR 0003/0009): 供应商应付 = 同项目同月状态「已结算」申请行有效金额
 * ROUND(amount×coef/100)+bonus 之和; 待结算金额 = 待商务/供应商/总经办/财务审批申请单列;
 * 草稿与已回退两类都不计; 其他应付 = 同项目同归属月已终审项目报销 (SettleOtherPayableQuery);
 * 项目应付 = 供应商应付 + 其他应付; 双侧结算差额 = 项目应收 − 供应商应付;
 * 项目结余 = 项目应收 − 项目应付。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleCustomerSummaryQueryService {

    private final SettleProjectRefMapper projectMapper;
    private final SettleOtherPayableQuery otherPayables;
    private final SettleApplyMapper applyMapper;
    private final SettleApplyLineMapper lineMapper;
    private final SettleCustomerMapper customerMapper;
    private final SettleCustomerLineMapper customerLineMapper;
    private final SettleLookupService lookup;
    private final SettleViewAssembler assembler;
    private final ProjectNoQuery projectNoQuery;

    /** PM 视角聚合 (同一棵树, 无客户字段; 只输出执行侧金额与明细) */
    public SettleProjectSummaryView projectSummary(SettleProjectRefMapper.CustomerProjRef project,
            String month) {
        Tree tree = build(project, month);
        List<SettleProjectSummaryView.Group> groups = new ArrayList<>();
        for (GroupRow row : tree.groups()) {
            groups.add(new SettleProjectSummaryView.Group(row.id(), row.name(),
                    SettleMapping.moneyOut(supplierTotal(row.stages())), pmStages(row.stages()),
                    SettleMapping.moneyOut(pendingTotal(row.stages()))));
        }
        BigDecimal other = otherPayables.total(project.pid(), month);
        BigDecimal payable = supplierTotalAll(tree).add(other);
        return new SettleProjectSummaryView(project.pcode(), OaTexts.text(project.pname()), month,
                SettleMapping.moneyOut(supplierTotalAll(tree)), groups,
                SettleMapping.moneyOut(supplierTotalAll(tree)), SettleMapping.moneyOut(pendingTotalAll(tree)),
                SettleMapping.moneyOut(other), SettleMapping.moneyOut(payable));
    }

    /** 商务视角聚合 (同 PM 树 + 客户字段; 未录入客户结算时客户金额/差额/结余恒 null) */
    public SettleBizSummaryView bizSummary(SettleProjectRefMapper.CustomerProjRef project, String month) {
        Tree tree = build(project, month);
        boolean entered = tree.entered();
        BigDecimal supplier = supplierTotalAll(tree);
        BigDecimal pending = pendingTotalAll(tree);
        BigDecimal other = otherPayables.total(project.pid(), month);
        BigDecimal payable = supplier.add(other);
        BigDecimal customer = entered ? tree.customerTotal() : null;
        Object totalOut = customer == null ? null : SettleMapping.moneyOut(customer);
        Object dualDiff = customer == null ? null
                : SettleMapping.moneyOut(SettleCustomerMapping.diff(customer, supplier));
        Object balance = customer == null ? null
                : SettleMapping.moneyOut(SettleCustomerMapping.diff(customer, payable));
        List<SettleBizSummaryView.Group> groups = new ArrayList<>();
        for (GroupRow row : tree.groups()) {
            groups.add(bizGroup(row, entered));
        }
        return new SettleBizSummaryView(project.pcode(), OaTexts.text(project.pname()), month,
                SettleMapping.moneyOut(supplier), groups, entered, totalOut, dualDiff,
                SettleMapping.moneyOut(supplier), SettleMapping.moneyOut(pending),
                SettleMapping.moneyOut(other), SettleMapping.moneyOut(payable),
                totalOut, dualDiff, balance);
    }

    private Tree build(SettleProjectRefMapper.CustomerProjRef project, String month) {
        Map<Long, SettleProjectRefMapper.CustStageRef> dict =
                SettleCustomerMapping.stageDict(projectMapper.customerStages());
        List<String> csIds = SettleCustomerMapping.customerStageIds(project.pcss(), project.pcs());
        Map<String, String> stageToCs = SettleCustomerMapping.stageToCs(csIds, dict);
        Map<String, StageAcc> acc = supplierAcc(project, month);
        List<SettleCustomerEntity> headers = customerHeaders(project, month);
        BigDecimal headerTotal = BigDecimal.ZERO;
        for (SettleCustomerEntity header : headers) {
            headerTotal = headerTotal.add(OaTexts.nvl(header.getAmountTotal()));
            mergeCustomerLines(header, acc, dict, stageToCs);
        }
        return new Tree(classify(csIds, dict, stageToCs, acc), !headers.isEmpty(), headerTotal);
    }

    private Map<String, StageAcc> supplierAcc(SettleProjectRefMapper.CustomerProjRef project, String month) {
        Map<String, StageAcc> acc = new LinkedHashMap<>();
        List<SettleApplyEntity> applies = applyMapper.selectList(Wrappers.<SettleApplyEntity>lambdaQuery()
                .eq(SettleApplyEntity::getProjectId, project.pid())
                .eq(SettleApplyEntity::getPeriod, month)
                .between(SettleApplyEntity::getStatus, SettleConstants.APPLY_STATUS_BIZ,
                        SettleConstants.APPLY_STATUS_SETTLED)
                .orderByAsc(SettleApplyEntity::getId));
        if (applies.isEmpty()) {
            return acc;
        }
        List<Long> ids = applies.stream().map(SettleApplyEntity::getId).toList();
        Map<Long, List<SettleApplyLineEntity>> byApply = new LinkedHashMap<>();
        for (SettleApplyLineEntity line : lineMapper.selectList(Wrappers.<SettleApplyLineEntity>lambdaQuery()
                .in(SettleApplyLineEntity::getApplyId, ids).orderByAsc(SettleApplyLineEntity::getId))) {
            byApply.computeIfAbsent(line.getApplyId(), k -> new ArrayList<>()).add(line);
        }
        Map<Long, String> stages = assembler.loadStages();
        Map<Long, String> supNames = lookup.supplierNames();
        for (SettleApplyEntity apply : applies) {
            List<SettleApplyLineEntity> lines = byApply.getOrDefault(apply.getId(), List.of());
            if (lines.isEmpty()) {
                addLineLessSupplierApply(acc, apply);
            }
            for (SettleApplyLineEntity line : lines) {
                addSupplierLine(acc, apply, line, stages.getOrDefault(line.getId(), EMPTY), supNames);
            }
        }
        return acc;
    }

    /** 历史/桩无明细申请: 回退申请头 amount_total 计入未归类阶段 (与应付汇总同口径) */
    private static void addLineLessSupplierApply(Map<String, StageAcc> acc, SettleApplyEntity apply) {
        StageAcc sa = acc.computeIfAbsent(EMPTY, k -> new StageAcc());
        BigDecimal eff = SettlePayableSupport.applyTotal(apply, List.of());
        if (SettlePayableSupport.settledApply(apply)) {
            sa.supplierAmount = sa.supplierAmount.add(eff);
        } else {
            sa.pendingAmount = sa.pendingAmount.add(eff);
        }
    }

    private void addSupplierLine(Map<String, StageAcc> acc, SettleApplyEntity apply,
            SettleApplyLineEntity line, String stage, Map<Long, String> supNames) {
        StageAcc sa = acc.computeIfAbsent(stage, k -> new StageAcc());
        BigDecimal eff = SettleLineStore.finalOf(line);
        if (!SettlePayableSupport.settledApply(apply)) {
            sa.pendingAmount = sa.pendingAmount.add(eff);
            return;
        }
        sa.supplierAmount = sa.supplierAmount.add(eff);
        Object price = line.getPrice() == null ? EMPTY : SettleMapping.decOut(line.getPrice());
        sa.supplierLines.add(new SettleProjectSummaryView.SupLine(
                projectNoQuery.supNo(apply.getSupplierId()),
                supNames.getOrDefault(apply.getSupplierId(), EMPTY), OaTexts.text(apply.getCode()),
                OaTexts.text(line.getDataType()), OaTexts.text(line.getUnit()),
                SettleMapping.decOut(line.getQty()), price, SettleMapping.moneyOut(eff)));
    }

    private List<SettleCustomerEntity> customerHeaders(SettleProjectRefMapper.CustomerProjRef project,
            String month) {
        return customerMapper.selectList(Wrappers.<SettleCustomerEntity>lambdaQuery()
                .eq(SettleCustomerEntity::getProjectId, project.pid())
                .eq(SettleCustomerEntity::getPeriod, month)
                .orderByAsc(SettleCustomerEntity::getId));
    }

    private void mergeCustomerLines(SettleCustomerEntity header, Map<String, StageAcc> acc,
            Map<Long, SettleProjectRefMapper.CustStageRef> dict, Map<String, String> stageToCs) {
        List<SettleCustomerLineEntity> rows = customerLineMapper.selectList(
                Wrappers.<SettleCustomerLineEntity>lambdaQuery()
                        .eq(SettleCustomerLineEntity::getCustomerId, header.getId())
                        .orderByAsc(SettleCustomerLineEntity::getSortNo)
                        .orderByAsc(SettleCustomerLineEntity::getId));
        for (SettleCustomerLineEntity line : rows) {
            String stage = OaTexts.text(line.getStage());
            if (!stageToCs.containsKey(stage)) {
                stage = firstStage(line.getCustomerStageId(), dict);
            }
            StageAcc sa = acc.computeIfAbsent(stage, k -> new StageAcc());
            BigDecimal amount = SettleCustomerMapping.finalAmount(line);
            sa.customerAmount = sa.customerAmount.add(amount);
            Object ar = line.getArPrice() == null ? EMPTY : SettleMapping.decOut(line.getArPrice());
            sa.customerLines.add(new SettleBizSummaryView.CustomerLine(
                    OaTexts.text(line.getDataType()), OaTexts.text(line.getUnit()),
                    SettleMapping.decOut(line.getQty()), ar, SettleMapping.moneyOut(amount),
                    OaTexts.text(line.getRemark())));
        }
    }

    private static String firstStage(String csId, Map<Long, SettleProjectRefMapper.CustStageRef> dict) {
        Long cid = OaTexts.longOr(OaTexts.trim(csId), null);
        SettleProjectRefMapper.CustStageRef row = cid == null ? null : dict.get(cid);
        List<String> stages = row == null ? List.of()
                : SettleCustomerMapping.stages(row);
        return stages.isEmpty() ? EMPTY : stages.get(0);
    }

    private List<GroupRow> classify(List<String> csIds, Map<Long, SettleProjectRefMapper.CustStageRef> dict,
            Map<String, String> stageToCs, Map<String, StageAcc> acc) {
        List<GroupRow> out = new ArrayList<>();
        for (String csId : csIds) {
            Long cid = OaTexts.longOr(csId, null);
            SettleProjectRefMapper.CustStageRef row = cid == null ? null : dict.get(cid);
            if (row == null) {
                continue;
            }
            List<StageRow> stages = stagesOf(csId, row, stageToCs, acc);
            if (!stages.isEmpty()) {
                out.add(new GroupRow(csId, OaTexts.text(row.name()), stages));
            }
        }
        List<StageRow> loose = looseStages(stageToCs, acc);
        if (!loose.isEmpty()) {
            out.add(new GroupRow(EMPTY, SettleConstants.UNCLASSIFIED, loose));
        }
        return out;
    }
    private List<StageRow> stagesOf(String csId, SettleProjectRefMapper.CustStageRef row,
            Map<String, String> stageToCs, Map<String, StageAcc> acc) {
        List<StageRow> stages = new ArrayList<>();
        Set<String> added = new HashSet<>();
        for (String stage : SettleCustomerMapping.stages(row)) {
            StageAcc sa = acc.get(stage);
            if (sa != null && csId.equals(stageToCs.get(stage)) && added.add(stage)) {
                stages.add(new StageRow(stage, sa));
            }
        }
        for (Map.Entry<String, StageAcc> entry : acc.entrySet()) {
            if (csId.equals(stageToCs.get(entry.getKey())) && added.add(entry.getKey())) {
                stages.add(new StageRow(entry.getKey(), entry.getValue()));
            }
        }
        return stages;
    }
    private List<StageRow> looseStages(Map<String, String> stageToCs, Map<String, StageAcc> acc) {
        List<StageRow> loose = new ArrayList<>();
        for (Map.Entry<String, StageAcc> entry : acc.entrySet()) {
            if (!stageToCs.containsKey(entry.getKey())) {
                loose.add(new StageRow(entry.getKey(), entry.getValue()));
            }
        }
        return loose;
    }
    private List<SettleProjectSummaryView.Stage> pmStages(List<StageRow> rows) {
        List<SettleProjectSummaryView.Stage> out = new ArrayList<>();
        for (StageRow row : rows) {
            out.add(new SettleProjectSummaryView.Stage(row.stage(),
                    SettleMapping.moneyOut(row.acc().supplierAmount), row.acc().supplierLines,
                    SettleMapping.moneyOut(row.acc().pendingAmount)));
        }
        return out;
    }
    private SettleBizSummaryView.Group bizGroup(GroupRow row, boolean entered) {
        List<SettleBizSummaryView.Stage> stages = new ArrayList<>();
        for (StageRow stage : row.stages()) {
            stages.add(bizStage(stage, entered));
        }
        BigDecimal supplier = supplierTotal(row.stages());
        BigDecimal customer = entered ? customerTotal(row.stages()) : null;
        return new SettleBizSummaryView.Group(row.id(), row.name(), SettleMapping.moneyOut(supplier),
                entered ? SettleMapping.moneyOut(customer) : null,
                entered ? SettleMapping.moneyOut(SettleCustomerMapping.diff(customer, supplier)) : null,
                stages, SettleMapping.moneyOut(pendingTotal(row.stages())));
    }
    private SettleBizSummaryView.Stage bizStage(StageRow row, boolean entered) {
        StageAcc acc = row.acc();
        BigDecimal customer = entered ? acc.customerAmount : null;
        return new SettleBizSummaryView.Stage(row.stage(),
                SettleMapping.moneyOut(acc.supplierAmount),
                entered ? SettleMapping.moneyOut(customer) : null,
                entered ? SettleMapping.moneyOut(SettleCustomerMapping.diff(customer, acc.supplierAmount)) : null,
                acc.supplierLines, entered ? acc.customerLines : List.of(),
                SettleMapping.moneyOut(acc.pendingAmount));
    }

}
