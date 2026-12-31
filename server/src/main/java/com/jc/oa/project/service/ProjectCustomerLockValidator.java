package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectCustomerLockResult;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjCustomerRefMapper;
import com.jc.oa.project.mapper.PrjPersonnelRefMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 换客户保存闸与人员联动 (ADR 0014 / ticket 05): 仅实际所属客户变化时校验目标客户选择权限、
 * 复核最新锁定事实并归一请求 (清旧对接人 / 商务负责人取与新客户池的交集);
 * 客户未变一律放行 (缺客户目录仍可维护其他获准字段).
 */
@Component
@RequiredArgsConstructor
public class ProjectCustomerLockValidator {

    private final ProjectCustomerLockQueryService lockQuery;
    private final RoleViewSource roleViews;
    private final PermissionPolicy permissionPolicy;
    private final PointGate pointGate;
    private final PrjPersonnelRefMapper personnelRef;
    private final PrjCustomerRefMapper customerRefs;

    /** rawCustomer 空 = 保持库里客户 (与 updateMain 同口径) */
    public Long target(PrjProjectEntity current, String rawCustomer) {
        return OaTexts.trim(rawCustomer).isEmpty()
                ? current.getCustomerId() : ProjectMapping.parseSup(rawCustomer);
    }

    public boolean changed(PrjProjectEntity current, Long target) {
        return !Objects.equals(current.getCustomerId(), target);
    }

    /** 换客户前复核最新锁定事实; 客户未变不触发换客户专属拦截 */
    public void assertCanChange(PrjProjectEntity current, Long target) {
        if (!changed(current, target)) {
            return;
        }
        ProjectCustomerLockResult lock = lockQuery.forProject(current.getId(), roleViews.current());
        if (!lock.locked()) {
            return;
        }
        String reasons = lock.reasons().isEmpty()
                ? ProjectConstants.CUSTOMER_LOCK_FALLBACK_REASON
                : String.join(ProjectConstants.SEP_DUNHAO, lock.reasons());
        throw ProjectErrorCode.CUSTOMER_LOCKED.of(reasons);
    }

    /** 目标客户须在当前角色可读的客户目录内 (ADR 0027: 须持 customer.tab.all 或负责该客户的 customer.tab.biz); 客户未变不检查 */
    private void assertTargetSelectable(PrjProjectEntity current, Long target) {
        if (!changed(current, target)) {
            return;
        }
        RoleView role = roleViews.current();
        boolean readable = role != null && !role.supplierSession()
                && permissionPolicy.readable(BootstrapKeys.CUSTOMERS, role);
        boolean hasAll = pointGate.holds("act:customer.tab.all");
        boolean hasBiz = !hasAll && pointGate.holds("act:customer.tab.biz");
        if (!readable || (!hasAll && !hasBiz) || target == null
                || customerRefs.customerNamesByIds(List.of(target)).isEmpty()) {
            throw ProjectErrorCode.CUSTOMER_FORBIDDEN.of();
        }
        if (hasBiz && (!OaTexts.hasText(role.nickname()) || !poolOf(target).contains(role.nickname()))) {
            throw ProjectErrorCode.CUSTOMER_FORBIDDEN.of();
        }
    }

    /** 换客户请求归一: 对接人缺键 = 清空; 商务负责人缺键 = 旧名单 ∩ 新客户池 (空则拒) */
    public ProjectSaveRequest prepare(PrjProjectEntity current, ProjectSaveRequest req, Long target) {
        assertTargetSelectable(current, target);
        assertCanChange(current, target);
        List<String> contacts = req.customerContacts() == null ? List.of() : req.customerContacts();
        List<String> bizOwners = req.bizOwners() == null ? intersectBizOwners(current, target)
                : req.bizOwners();
        return req.withSwitchedCustomer(bizOwners, contacts);
    }

    private List<String> intersectBizOwners(PrjProjectEntity current, Long target) {
        List<String> pool = poolOf(target);
        List<String> kept = new ArrayList<>();
        for (String name : storedBizOwners(current)) {
            if (pool.contains(name)) {
                kept.add(name);
            }
        }
        if (!kept.isEmpty()) {
            return kept;
        }
        if (pool.isEmpty()) {
            throw ProjectErrorCode.BIZ_POOL_UNAVAILABLE.of(target == null
                    ? ProjectConstants.BIZ_POOL_NO_CUST : ProjectConstants.BIZ_POOL_EMPTY);
        }
        throw ProjectErrorCode.BIZ_OWNER_REQUIRED.of();
    }

    private List<String> poolOf(Long customerId) {
        return customerId == null ? List.of()
                : ProjectMapping.csvNameList(personnelRef.customerOwners(customerId));
    }

    private static List<String> storedBizOwners(PrjProjectEntity current) {
        List<String> stored = ProjectMapping.nameList(current.getBizOwners());
        if (stored.isEmpty() && OaTexts.hasText(current.getBizOwner())) {
            return ProjectMapping.normalizeExternal(List.of(current.getBizOwner()));
        }
        return stored;
    }
}
