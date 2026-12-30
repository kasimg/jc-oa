package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/** 结算申请↔在用结算单绑定查询 (状态非已退回) —— 删除边界与成单复核共用同一查询形态. */
final class SettleBillBindingSupport {

    private SettleBillBindingSupport() {
    }

    static boolean anyActiveBill(Collection<Long> applyIds, SettleBillApplyMapper billApplyMapper,
            SettleBillMapper billMapper) {
        return !activeApplyIds(applyIds, billApplyMapper, billMapper).isEmpty();
    }

    /** 挂在使用中结算单 (状态非已退回) 上的申请 id 集 */
    static Set<Long> activeApplyIds(Collection<Long> applyIds, SettleBillApplyMapper billApplyMapper,
            SettleBillMapper billMapper) {
        if (applyIds == null || applyIds.isEmpty()) {
            return Set.of();
        }
        List<SettleBillApplyEntity> links = billApplyMapper.selectList(
                Wrappers.<SettleBillApplyEntity>lambdaQuery()
                        .in(SettleBillApplyEntity::getApplyId, applyIds));
        if (links.isEmpty()) {
            return Set.of();
        }
        List<Long> billIds = links.stream().map(SettleBillApplyEntity::getBillId)
                .distinct().toList();
        Set<Long> activeBills = billMapper.selectList(Wrappers.<SettleBillEntity>lambdaQuery()
                        .in(SettleBillEntity::getId, billIds)
                        .ne(SettleBillEntity::getStatus, SettleConstants.BILL_STATUS_RETURNED))
                .stream().map(SettleBillEntity::getId).collect(java.util.stream.Collectors.toSet());
        Set<Long> out = new java.util.LinkedHashSet<>();
        for (SettleBillApplyEntity link : links) {
            if (activeBills.contains(link.getBillId())) {
                out.add(link.getApplyId());
            }
        }
        return out;
    }
}
