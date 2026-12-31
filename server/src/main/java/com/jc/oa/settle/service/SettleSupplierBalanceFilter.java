package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 供应商余额行项目/客户/数据范围筛选 (ticket 09): 项目编号精确, 客户按项目主档 id/全称/简称包含;
 * 非全量内部角色按可见项目集裁行; 供应商会话走 self 白名单不叠项目范围.
 * 跨项目结算单命中任一关联申请项目即整单保留 (不按项目分摊).
 */
final class SettleSupplierBalanceFilter {

    private final String project;
    private final String customer;
    private final Map<Long, LedgerProjectRef> refs;
    private final Set<String> visible;
    private final Set<String> allowedProjects;

    private SettleSupplierBalanceFilter(String project, String customer,
            Map<Long, LedgerProjectRef> refs, Set<String> visible, Set<String> allowedProjects) {
        this.project = project;
        this.customer = customer;
        this.refs = refs;
        this.visible = visible;
        this.allowedProjects = allowedProjects;
    }

    static SettleSupplierBalanceFilter of(RoleView role, boolean supplierSelf, Set<String> heldPoints,
            String project, String customer, SettleReconcileRefMapper mapper,
            ProjectRowsSource projectRows) {
        return of(role, supplierSelf, heldPoints, project, customer, null, mapper, projectRows);
    }

    /** allowedProjects: 经营分析预裁的可见/筛选项目编号集 (null = 不额外限制; 空集 = 全不命中) */
    static SettleSupplierBalanceFilter of(RoleView role, boolean supplierSelf, Set<String> heldPoints,
            String project, String customer, Set<String> allowedProjects,
            SettleReconcileRefMapper mapper, ProjectRowsSource projectRows) {
        String proj = OaTexts.trim(project);
        String cust = OaTexts.trim(customer);
        Set<String> vis = visible(role, supplierSelf, heldPoints, projectRows);
        Map<Long, LedgerProjectRef> refs = proj.isEmpty() && cust.isEmpty() && vis == null
                && allowedProjects == null ? null : loadRefs(mapper);
        return new SettleSupplierBalanceFilter(proj, cust, refs, vis, allowedProjects);
    }

    private static Set<String> visible(RoleView role, boolean supplierSelf, Set<String> heldPoints,
            ProjectRowsSource projectRows) {
        if (role == null || supplierSelf) {
            return null;
        }
        Set<String> held = heldPoints == null ? Set.of() : heldPoints;
        if (PermissionConstants.ADMIN.equals(role.base()) || ProjectTabScopeRules.hasAll(held)) {
            return null;
        }
        return ProjectTabScopeRules.visibleProjectIds(projectRows.projectRows(), role.nickname(), held);
    }

    private static Map<Long, LedgerProjectRef> loadRefs(SettleReconcileRefMapper mapper) {
        Map<Long, LedgerProjectRef> out = new LinkedHashMap<>();
        for (LedgerProjectRef ref : mapper.ledgerProjects()) {
            if (ref.pid() != null) {
                out.put(ref.pid(), ref);
            }
        }
        return out;
    }

    boolean applyMatches(Long projectId) {
        return projectMatch(projectId);
    }

    boolean billMatches(SettlePayableSource.Snapshot snap, SettleBillEntity bill) {
        if (refs == null) {
            return true;
        }
        List<SettleBillApplyEntity> links = snap.linksByBill.getOrDefault(bill.getId(), List.of());
        if (links.isEmpty()) {
            return project.isEmpty() && customer.isEmpty() && visible == null
                    && allowedProjects == null;
        }
        for (SettleBillApplyEntity link : links) {
            SettleApplyEntity apply = snap.applyById.get(link.getApplyId());
            if (apply != null && projectMatch(apply.getProjectId())) {
                return true;
            }
        }
        return false;
    }

    private boolean projectMatch(Long projectId) {
        if (refs == null) {
            return true;
        }
        LedgerProjectRef ref = projectId == null ? null : refs.get(projectId);
        if ((!project.isEmpty() || !customer.isEmpty())
                && !SettleReconcileSupport.projectMatches(ref, project, customer)) {
            return false;
        }
        String pcode = ref == null ? EMPTY : OaTexts.text(ref.pcode());
        if (visible != null && !visible.contains(pcode)) {
            return false;
        }
        return allowedProjects == null || allowedProjects.contains(pcode);
    }
}
