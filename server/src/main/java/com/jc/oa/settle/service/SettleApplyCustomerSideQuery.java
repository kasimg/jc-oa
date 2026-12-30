package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RoleView;
import java.util.LinkedHashSet;
import com.jc.oa.settle.dto.SettleCustomerSideView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleCustomerLineMapper;
import com.jc.oa.settle.mapper.SettleCustomerMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 结算申请明细商务视角客户侧快照装配: 仅对有权查看客户结算的项目 (管理员/商务负责人)
 * 按执行计价明细归属带出客户计价行类型/单位/单价与同月客户结算数量/金额。
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SettleApplyCustomerSideQuery {

    private final SettleProjectRefMapper projectMapper;
    private final SettleCustomerMapper customerMapper;
    private final SettleCustomerLineMapper customerLineMapper;
    private final SettleBizApproveGate bizGate;

    /** 申请行 → 客户侧快照; 仅管理员/项目商务负责人可见, PM/供应商无键 */
    Map<Long, SettleCustomerSideView> forRows(List<SettleApplyEntity> rows,
            List<SettleApplyLineEntity> lines, RoleView me) {
        if (me == null || me.supplierSession() || lines.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> projectOf = new LinkedHashMap<>();
        Map<Long, String> periodOf = new LinkedHashMap<>();
        Set<Long> projectIds = new LinkedHashSet<>();
        for (SettleApplyEntity row : rows) {
            if (row.getProjectId() == null) {
                continue;
            }
            projectOf.put(row.getId(), row.getProjectId());
            periodOf.put(row.getId(), OaTexts.text(row.getPeriod()));
            projectIds.add(row.getProjectId());
        }
        return sides(lines, projectOf, periodOf, allowed(projectIds, me));
    }

    private Set<Long> allowed(Set<Long> projectIds, RoleView me) {
        Set<Long> out = new LinkedHashSet<>();
        if (PermissionConstants.ADMIN.equals(me.base())) {
            out.addAll(projectIds);
            return out;
        }
        Map<Long, Set<String>> owners = bizGate.bizOwnersOf(projectIds);
        String nick = OaTexts.trim(OaTexts.text(me.nickname()));
        for (Long pid : projectIds) {
            if (owners.getOrDefault(pid, Set.of()).contains(nick)) {
                out.add(pid);
            }
        }
        return out;
    }

    /** 行 id → 客户侧快照; 仅允许项目集合内行出值, 其余无键 */
    Map<Long, SettleCustomerSideView> sides(List<SettleApplyLineEntity> lines,
            Map<Long, Long> applyProject, Map<Long, String> applyPeriod, Set<Long> allowedProjectIds) {
        Map<Long, SettleCustomerSideView> out = new LinkedHashMap<>();
        if (allowedProjectIds.isEmpty()) {
            return out;
        }
        Map<Long, SettleProjectRefMapper.CustPricingRef> cpById = new LinkedHashMap<>();
        Map<Long, Long> comboToCp = new LinkedHashMap<>();
        loadConfig(allowedProjectIds, cpById, comboToCp);
        Map<String, SavedAcc> prior = customerLines(allowedProjectIds);
        for (SettleApplyLineEntity line : lines) {
            Long projectId = applyProject.get(line.getApplyId());
            if (projectId == null || !allowedProjectIds.contains(projectId)) {
                continue;
            }
            Long cpId = line.getCustomerPricingId() != null ? line.getCustomerPricingId()
                    : (line.getCombinationRowId() == null ? null : comboToCp.get(line.getCombinationRowId()));
            SettleProjectRefMapper.CustPricingRef cp = cpId == null ? null : cpById.get(cpId);
            if (cp == null) {
                continue;
            }
            String period = OaTexts.text(applyPeriod.get(line.getApplyId()));
            out.put(line.getId(), sideOf(cpId, cp, prior.get(savedKey(projectId, period, cpId))));
        }
        return out;
    }

    private void loadConfig(Set<Long> projectIds, Map<Long, SettleProjectRefMapper.CustPricingRef> cpById,
            Map<Long, Long> comboToCp) {
        for (Long pid : projectIds) {
            for (SettleProjectRefMapper.CustPricingRef cp : projectMapper.customerPricingRows(pid)) {
                cpById.put(cp.id(), cp);
            }
            for (SettleProjectRefMapper.ExecDetailRef d : projectMapper.execDetails(pid)) {
                if (d.customerPricingId() != null) {
                    comboToCp.put(d.cid(), d.customerPricingId());
                }
            }
        }
    }

    private static SettleCustomerSideView sideOf(Long cpId, SettleProjectRefMapper.CustPricingRef cp,
            SavedAcc saved) {
        Object price = cp.arPrice() == null ? EMPTY : SettleMapping.decOut(cp.arPrice());
        BigDecimal qty = saved == null ? BigDecimal.ZERO : saved.qty();
        BigDecimal amount = saved == null ? BigDecimal.ZERO : saved.amount();
        if (saved != null && saved.ar() != null) {
            price = SettleMapping.decOut(saved.ar());
        }
        return new SettleCustomerSideView(String.valueOf(cpId), OaTexts.text(cp.dataType()),
                OaTexts.text(cp.unit()), SettleMapping.decOut(qty), price, SettleMapping.moneyOut(amount));
    }

    /** 同月已存客户结算行 (同月多期相加): 表头一次查 + 明细一次查 (不逐表头回查) */
    private Map<String, SavedAcc> customerLines(Set<Long> projectIds) {
        Map<Long, SettleCustomerEntity> headerById = new LinkedHashMap<>();
        for (SettleCustomerEntity header : customerMapper.selectList(
                Wrappers.<SettleCustomerEntity>lambdaQuery().in(SettleCustomerEntity::getProjectId, projectIds))) {
            headerById.put(header.getId(), header);
        }
        Map<String, SavedAcc> out = new LinkedHashMap<>();
        if (headerById.isEmpty()) {
            return out;
        }
        for (SettleCustomerLineEntity line : customerLineMapper.selectList(
                Wrappers.<SettleCustomerLineEntity>lambdaQuery()
                        .in(SettleCustomerLineEntity::getCustomerId, headerById.keySet())
                        .orderByAsc(SettleCustomerLineEntity::getId))) {
            mergeSavedLine(out, headerById.get(line.getCustomerId()), line);
        }
        return out;
    }

    private static void mergeSavedLine(Map<String, SavedAcc> out, SettleCustomerEntity header,
            SettleCustomerLineEntity line) {
        if (header == null || line.getCustomerPricingId() == null) {
            return;
        }
        String key = savedKey(header.getProjectId(), OaTexts.text(header.getPeriod()),
                line.getCustomerPricingId());
        SavedAcc old = out.get(key);
        BigDecimal qty = OaTexts.nvl(line.getQty()).add(old == null ? BigDecimal.ZERO : old.qty());
        BigDecimal amount = SettleCustomerMapping.finalAmount(line)
                .add(old == null ? BigDecimal.ZERO : old.amount());
        BigDecimal ar = old != null && old.ar() != null ? old.ar() : line.getArPrice();
        out.put(key, new SavedAcc(qty, amount, ar));
    }

    private static String savedKey(Long projectId, String period, Long cpId) {
        return projectId + "|" + period + "|" + cpId;
    }

    private record SavedAcc(BigDecimal qty, BigDecimal amount, BigDecimal ar) {
    }
}
