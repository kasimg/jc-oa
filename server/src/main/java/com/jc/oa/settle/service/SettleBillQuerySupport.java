package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.fin.dto.FinMatchedTotalsView;
import com.jc.oa.fin.service.FinFlowMatchQuery;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleBillLogView;
import com.jc.oa.settle.dto.SettleBillPaymentView;
import com.jc.oa.settle.dto.SettleBillView;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillLogEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapper.SettleBillLogMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapper.SettleBillPaymentMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算单读链路与分签裁行装配 (由 {@link SettleQueryService} 委托)。
 */
@Component
@RequiredArgsConstructor
class SettleBillQuerySupport {

    private final SettleBillMapper billMapper;
    private final SettleBillLogMapper billLogMapper;
    private final SettleBillPaymentMapper billPaymentMapper;
    private final SettleLookupService lookup;
    private final SettleViewAssembler assembler;
    private final FinFlowMatchQuery flowMatchQuery;
    private final RoleViewSource roleViews;
    private final SettleTabScopeSupport tabScope;

    List<SettleBillView> bills() {
        RoleView me = roleViews.current();
        if (me == null) {
            return new ArrayList<>();
        }
        List<SettleBillEntity> rows = billMapper.selectList(Wrappers.<SettleBillEntity>lambdaQuery()
                .orderByDesc(SettleBillEntity::getCreatedAt));
        if (rows.isEmpty()) {
            return new ArrayList<>();
        }
        if (!me.supplierSession() && !tabScope.canAccessBillAll()) {
            rows = filterByVisibleProjects(rows, me.nickname());
        }
        return viewsOf(rows);
    }

    List<SettleBillView> billTabs(String tab) {
        String key = OaTexts.blankToNull(OaTexts.trim(tab));
        if (key == null || !SettleConstants.BILL_TABS.contains(key)) {
            throw SettleErrorCode.TAB_INVALID.of();
        }
        if (SettleConstants.TAB_ALL.equals(key)) {
            if (!tabScope.canAccessBillAll()) {
                throw SettleErrorCode.TAB_FORBIDDEN.of();
            }
        } else if (!tabScope.canAccessBillBiz()) {
            throw SettleErrorCode.TAB_FORBIDDEN.of();
        }
        RoleView me = roleViews.current();
        if (me == null) {
            return new ArrayList<>();
        }
        List<SettleBillEntity> rows = billMapper.selectList(Wrappers.<SettleBillEntity>lambdaQuery()
                .orderByDesc(SettleBillEntity::getCreatedAt));
        if (rows.isEmpty()) {
            return new ArrayList<>();
        }
        if (SettleConstants.TAB_BIZ.equals(key)) {
            rows = tabScope.canAccessBillAll()
                    ? filterByBizOwner(rows, me.nickname())
                    : filterByVisibleProjects(rows, me.nickname());
        }
        return viewsOf(rows);
    }

    SettleBillView billRowOf(long id) {
        SettleBillEntity row = SettleErrorCode.NOT_FOUND.require(billMapper.selectById(id));
        Map<Long, List<String>> projectIds = lookup.billProjectCodes();
        return assembler.billView(row, lookup.supplierNames(),
                assembler.loadBillLogs(billLogRows(List.of(id)), lookup.accounts()),
                flowMatchQuery.matchedTotalsByDoc(List.of(row.getCode())),
                assembler.loadBillPayments(billPaymentRows(List.of(id))),
                projectIds.getOrDefault(row.getId(), List.of()), lookup.supplierAccounts());
    }

    /** 旧基线 projectScopeKeys 口径: 无 bill.all 角色的结算单按项目页签可见项目并集裁行 */
    private List<SettleBillEntity> filterByVisibleProjects(List<SettleBillEntity> rows, String nickname) {
        Set<String> visible = tabScope.visibleProjectCodesByTabs(nickname);
        if (visible.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, List<String>> projectIds = lookup.billProjectCodes();
        return rows.stream()
                .filter(b -> projectIds.getOrDefault(b.getId(), List.of()).stream().anyMatch(visible::contains))
                .toList();
    }

    private List<SettleBillEntity> filterByBizOwner(List<SettleBillEntity> rows, String nickname) {
        Set<String> bizCodes = tabScope.bizProjectCodes(nickname);
        if (bizCodes.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, List<String>> projectIds = lookup.billProjectCodes();
        return rows.stream()
                .filter(b -> projectIds.getOrDefault(b.getId(), List.of()).stream().anyMatch(bizCodes::contains))
                .toList();
    }

    private List<SettleBillView> viewsOf(List<SettleBillEntity> rows) {
        if (rows.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, String> sups = lookup.supplierNames();
        List<Long> ids = rows.stream().map(SettleBillEntity::getId).toList();
        Map<Long, List<SettleBillLogView>> logs = assembler.loadBillLogs(billLogRows(ids), lookup.accounts());
        FinMatchedTotalsView flowMatched = flowMatchQuery.matchedTotalsByDoc(
                rows.stream().map(SettleBillEntity::getCode).toList());
        Map<Long, List<SettleBillPaymentView>> payments = assembler.loadBillPayments(billPaymentRows(ids));
        Map<Long, List<String>> projectIds = lookup.billProjectCodes();
        List<SettleRefMapper.DefAcct> supAccounts = lookup.supplierAccounts();
        return rows.stream().map(r -> assembler.billView(r, sups, logs, flowMatched, payments,
                projectIds.getOrDefault(r.getId(), List.of()), supAccounts)).collect(Collectors.toList());
    }

    private List<SettleBillLogEntity> billLogRows(List<Long> ids) {
        return billLogMapper.selectList(Wrappers.<SettleBillLogEntity>lambdaQuery()
                .in(SettleBillLogEntity::getBillId, ids).orderByAsc(SettleBillLogEntity::getId));
    }

    private List<SettleBillPaymentEntity> billPaymentRows(List<Long> ids) {
        return billPaymentMapper.selectList(Wrappers.<SettleBillPaymentEntity>lambdaQuery()
                .in(SettleBillPaymentEntity::getBillId, ids).orderByAsc(SettleBillPaymentEntity::getId));
    }
}
