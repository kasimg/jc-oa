package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapper.SettleApplyLineMapper;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapper.SettleBillPaymentMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 供应商应付/实付/余额读模型装载件 (ticket 06): 一次装载结算申请/明细/结算单/挂单/付款台账/项目与供应商名,
 * 后续口径计算全在内存按业务月份归集 (域内量级小, 与 settleMonths 同款; 禁 N+1)。
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SettlePayableSource {

    private final SettleApplyMapper applyMapper;
    private final SettleApplyLineMapper lineMapper;
    private final SettleBillMapper billMapper;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleBillPaymentMapper paymentMapper;
    private final SettleProjectRefMapper projectRefMapper;
    private final SettleLookupService lookup;
    private final SettleViewAssembler assembler;

    /** 一次装载快照 (全部按 id 正序, 口径计算只看内容不看顺序的已排序列表; 包内字段直读) */
    static final class Snapshot {
        final List<SettleApplyEntity> applies;
        final Map<Long, SettleApplyEntity> applyById;
        final Map<Long, List<SettleApplyLineEntity>> linesByApply;
        final List<SettleBillEntity> bills;
        final Map<Long, SettleBillEntity> billById;
        final Map<Long, List<SettleBillApplyEntity>> linksByBill;
        final Map<Long, Long> billIdOfApply;
        final Map<Long, List<SettleBillPaymentEntity>> paymentsByBill;
        final Map<Long, String> projectCodeById;
        final Map<String, String> projectNameByCode;
        final Map<Long, String> supplierNames;
        final Map<Long, String> stages;

        Snapshot(List<SettleApplyEntity> applies, Map<Long, SettleApplyEntity> applyById,
                Map<Long, List<SettleApplyLineEntity>> linesByApply, List<SettleBillEntity> bills,
                Map<Long, SettleBillEntity> billById, Map<Long, List<SettleBillApplyEntity>> linksByBill,
                Map<Long, Long> billIdOfApply, Map<Long, List<SettleBillPaymentEntity>> paymentsByBill,
                Map<Long, String> projectCodeById, Map<String, String> projectNameByCode,
                Map<Long, String> supplierNames, Map<Long, String> stages) {
            this.applies = applies;
            this.applyById = applyById;
            this.linesByApply = linesByApply;
            this.bills = bills;
            this.billById = billById;
            this.linksByBill = linksByBill;
            this.billIdOfApply = billIdOfApply;
            this.paymentsByBill = paymentsByBill;
            this.projectCodeById = projectCodeById;
            this.projectNameByCode = projectNameByCode;
            this.supplierNames = supplierNames;
            this.stages = stages;
        }
    }

    Snapshot load() {
        List<SettleApplyEntity> applies = applyMapper.selectList(
                Wrappers.<SettleApplyEntity>lambdaQuery().orderByAsc(SettleApplyEntity::getId));
        Map<Long, SettleApplyEntity> applyById = new LinkedHashMap<>();
        List<Long> applyIds = new ArrayList<>();
        for (SettleApplyEntity apply : applies) {
            applyById.put(apply.getId(), apply);
            applyIds.add(apply.getId());
        }
        Map<Long, List<SettleApplyLineEntity>> linesByApply = loadLines(applyIds);
        List<SettleBillEntity> bills = billMapper.selectList(
                Wrappers.<SettleBillEntity>lambdaQuery().orderByAsc(SettleBillEntity::getId));
        Map<Long, SettleBillEntity> billById = new LinkedHashMap<>();
        for (SettleBillEntity bill : bills) {
            billById.put(bill.getId(), bill);
        }
        Map<Long, List<SettleBillApplyEntity>> linksByBill = new LinkedHashMap<>();
        Map<Long, Long> billIdOfApply = new LinkedHashMap<>();
        for (SettleBillApplyEntity link : billApplyMapper.selectList(
                Wrappers.<SettleBillApplyEntity>lambdaQuery().orderByAsc(SettleBillApplyEntity::getId))) {
            linksByBill.computeIfAbsent(link.getBillId(), k -> new ArrayList<>()).add(link);
            billIdOfApply.put(link.getApplyId(), link.getBillId());
        }
        Map<Long, List<SettleBillPaymentEntity>> paymentsByBill = new LinkedHashMap<>();
        for (SettleBillPaymentEntity payment : paymentMapper.selectList(
                Wrappers.<SettleBillPaymentEntity>lambdaQuery().orderByAsc(SettleBillPaymentEntity::getId))) {
            paymentsByBill.computeIfAbsent(payment.getBillId(), k -> new ArrayList<>()).add(payment);
        }
        Projects projects = loadProjects();
        return new Snapshot(applies, applyById, linesByApply, bills, billById, linksByBill,
                billIdOfApply, paymentsByBill, projects.codeById, projects.nameByCode,
                lookup.supplierNames(), assembler.loadStages());
    }

    private Map<Long, List<SettleApplyLineEntity>> loadLines(List<Long> applyIds) {
        Map<Long, List<SettleApplyLineEntity>> out = new LinkedHashMap<>();
        if (applyIds.isEmpty()) {
            return out;
        }
        for (SettleApplyLineEntity line : lineMapper.selectList(Wrappers.<SettleApplyLineEntity>lambdaQuery()
                .in(SettleApplyLineEntity::getApplyId, applyIds).orderByAsc(SettleApplyLineEntity::getId))) {
            out.computeIfAbsent(line.getApplyId(), k -> new ArrayList<>()).add(line);
        }
        return out;
    }

    private Projects loadProjects() {
        Map<Long, String> codeById = new LinkedHashMap<>();
        Map<String, String> nameByCode = new LinkedHashMap<>();
        for (SettleProjectRefMapper.ScopeRef row : projectRefMapper.scopeIndex()) {
            codeById.put(row.pid(), OaTexts.text(row.pcode()));
            if (OaTexts.hasText(row.pcode())) {
                nameByCode.putIfAbsent(row.pcode(), OaTexts.text(row.pname()));
            }
        }
        return new Projects(codeById, nameByCode);
    }

    private static final class Projects {
        final Map<Long, String> codeById;
        final Map<String, String> nameByCode;

        Projects(Map<Long, String> codeById, Map<String, String> nameByCode) {
            this.codeById = codeById;
            this.nameByCode = nameByCode;
        }
    }
}
