package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectCustomerLockAccessConstants;
import com.jc.oa.project.dto.ProjectCustomerLockResult;
import com.jc.oa.project.entity.PrjCustomerLockEntity;
import com.jc.oa.project.enums.ProjectCustomerLockTypeEnum;
import com.jc.oa.project.enums.ProjectLogActionEnum;
import com.jc.oa.project.mapper.DailyReportMapper;
import com.jc.oa.project.mapper.PrjChangeLogMapper;
import com.jc.oa.project.mapper.PrjCustomerLockMapper;
import com.jc.oa.project.mapper.PrjCustomerLockRefMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 所属客户锁定判定读服务 (ADR 0014 / ticket 02): 永久事实表 ∪ 当前/可追溯证据.
 * 读装配与保存复核同源; 写入口首次落事实后, 删除日报/完成量归零也不会解锁.
 * 03/04 追加结算/财务事实: 在枚举追加类型 + 此服务补存量证据/权限过滤, 其余自动生效.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ProjectCustomerLockQueryService {

    private final PrjCustomerLockMapper lockMapper;
    private final DailyReportMapper dailyMapper;
    private final PrjChangeLogMapper changeLogMapper;
    private final PrjPricingMapper pricingMapper;
    private final PrjCustomerLockRefMapper refMapper;

    /** 单项目判定 (详情单行/保存复核); role 决定可见原因集合 */
    public ProjectCustomerLockResult forProject(long projectId, RoleView role) {
        List<ProjectCustomerLockResult> rows = forProjects(List.of(projectId), role);
        return rows.isEmpty() ? ProjectCustomerLockResult.unlocked() : rows.get(0);
    }

    /** 批量判定 (列表页防 N+1); 返回顺序与入参 projectIds 一致; 证据查询按项目 id 过滤 */
    public List<ProjectCustomerLockResult> forProjects(List<Long> projectIds, RoleView role) {
        if (projectIds.isEmpty()) {
            return List.of();
        }
        Map<Long, Set<ProjectCustomerLockTypeEnum>> byProject = new LinkedHashMap<>();
        for (Long id : projectIds) {
            byProject.put(id, new LinkedHashSet<>());
        }
        List<Long> ids = List.copyOf(byProject.keySet());
        loadFacts(ids, byProject);
        markProductionEvidence(ids, byProject);
        markFinanceEvidence(ids, byProject);
        markSettlementEvidence(ids, byProject);
        List<ProjectCustomerLockResult> out = new ArrayList<>(projectIds.size());
        for (Long id : projectIds) {
            out.add(resultOf(byProject.get(id), role));
        }
        return out;
    }

    private void markProductionEvidence(List<Long> projectIds,
            Map<Long, Set<ProjectCustomerLockTypeEnum>> byProject) {
        mark(byProject, dailyMapper.projectIdsWithReport(projectIds), ProjectCustomerLockTypeEnum.DAILY_REPORT);
        mark(byProject, changeLogMapper.projectIdsWithDailyAction(ProjectLogActionEnum.DAILY.code(),
                ProjectLogActionEnum.DAILY_DEL.code(), projectIds), ProjectCustomerLockTypeEnum.DAILY_REPORT);
        mark(byProject, pricingMapper.projectIdsWithPositiveDone(projectIds), ProjectCustomerLockTypeEnum.MANUAL_DONE);
        mark(byProject, refMapper.projectIdsWithManualDoneHistory(projectIds), ProjectCustomerLockTypeEnum.MANUAL_DONE);
        mark(byProject, refMapper.projectIdsWithBaseTaskDailyPositive(projectIds),
                ProjectCustomerLockTypeEnum.BASE_TASK_DONE);
        mark(byProject, refMapper.projectIdsWithBaseTaskDailyLogPositive(projectIds),
                ProjectCustomerLockTypeEnum.BASE_TASK_DONE);
    }

    private void markFinanceEvidence(List<Long> projectIds,
            Map<Long, Set<ProjectCustomerLockTypeEnum>> byProject) {
        mark(byProject, refMapper.projectIdsWithReimbursement(projectIds),
                ProjectCustomerLockTypeEnum.REIMBURSEMENT);
        mark(byProject, refMapper.projectIdsWithProjectExpense(projectIds),
                ProjectCustomerLockTypeEnum.PROJECT_EXPENSE);
        mark(byProject, refMapper.projectIdsWithProjectExpenseHistory(projectIds),
                ProjectCustomerLockTypeEnum.PROJECT_EXPENSE);
        mark(byProject, refMapper.projectIdsWithInvoice(projectIds), ProjectCustomerLockTypeEnum.INVOICE);
        mark(byProject, refMapper.projectIdsWithTrailDoc(TrailDocTypeEnum.SALES_INVOICE.code(), projectIds),
                ProjectCustomerLockTypeEnum.INVOICE);
        mark(byProject, refMapper.projectIdsWithTrailProjectBefore(TrailDocTypeEnum.SALES_INVOICE.code(), projectIds),
                ProjectCustomerLockTypeEnum.INVOICE);
        mark(byProject, refMapper.projectIdsWithReceivable(projectIds), ProjectCustomerLockTypeEnum.RECEIVABLE);
        mark(byProject, refMapper.projectIdsWithTrailDoc(TrailDocTypeEnum.RECEIVABLE.code(), projectIds),
                ProjectCustomerLockTypeEnum.RECEIVABLE);
        mark(byProject, refMapper.projectIdsWithTrailProjectBefore(TrailDocTypeEnum.RECEIVABLE.code(), projectIds),
                ProjectCustomerLockTypeEnum.RECEIVABLE);
        mark(byProject, refMapper.projectIdsWithReceipt(projectIds), ProjectCustomerLockTypeEnum.RECEIPT);
        mark(byProject, refMapper.projectIdsWithLegacyReceipt(projectIds), ProjectCustomerLockTypeEnum.RECEIPT);
        mark(byProject, refMapper.projectIdsWithTrailDoc(TrailDocTypeEnum.RECEIPT.code(), projectIds),
                ProjectCustomerLockTypeEnum.RECEIPT);
    }

    private void markSettlementEvidence(List<Long> projectIds,
            Map<Long, Set<ProjectCustomerLockTypeEnum>> byProject) {
        mark(byProject, refMapper.projectIdsWithSupplierSettleSubmitted(projectIds),
                ProjectCustomerLockTypeEnum.SUPPLIER_SETTLE_SUBMIT);
        mark(byProject, refMapper.projectIdsWithCustomerSettle(projectIds),
                ProjectCustomerLockTypeEnum.CUSTOMER_SETTLE);
    }

    private void loadFacts(List<Long> projectIds, Map<Long, Set<ProjectCustomerLockTypeEnum>> byProject) {
        List<PrjCustomerLockEntity> facts = lockMapper.selectList(
                Wrappers.<PrjCustomerLockEntity>lambdaQuery()
                        .in(PrjCustomerLockEntity::getProjectId, projectIds));
        for (PrjCustomerLockEntity fact : facts) {
            Set<ProjectCustomerLockTypeEnum> set = byProject.get(fact.getProjectId());
            ProjectCustomerLockTypeEnum type = ProjectCustomerLockTypeEnum.ofCode(fact.getLockType());
            if (set != null && type != null) {
                set.add(type);
            }
        }
    }

    private static void mark(Map<Long, Set<ProjectCustomerLockTypeEnum>> byProject, List<Long> ids,
            ProjectCustomerLockTypeEnum type) {
        for (Long id : ids) {
            Set<ProjectCustomerLockTypeEnum> set = byProject.get(id);
            if (set != null) {
                set.add(type);
            }
        }
    }

    private static ProjectCustomerLockResult resultOf(Set<ProjectCustomerLockTypeEnum> types, RoleView role) {
        if (types.isEmpty()) {
            return ProjectCustomerLockResult.unlocked();
        }
        List<String> reasons = new ArrayList<>();
        for (ProjectCustomerLockTypeEnum type : ProjectCustomerLockTypeEnum.values()) {
            if (types.contains(type) && visible(type, role)) {
                reasons.add(type.reason());
            }
        }
        return new ProjectCustomerLockResult(true, List.copyOf(reasons), ProjectConstants.CUSTOMER_LOCK_GUIDE);
    }

    /**
     * 原因可见性按归属域读取权限过滤: 生产事实对项目可见者恒可见; 结算/财务事实须持对应域权限,
     * 仅原因文本 (不含金额/单据). 供应商会话一律隐藏.
     */
    private static boolean visible(ProjectCustomerLockTypeEnum type, RoleView role) {
        if (role == null || type == null) {
            return false;
        }
        if (isProduction(type)) {
            return true;
        }
        if (role.supplierSession()) {
            return false;
        }
        return financeVisible(type, role);
    }

    private static boolean isProduction(ProjectCustomerLockTypeEnum type) {
        return type == ProjectCustomerLockTypeEnum.DAILY_REPORT
                || type == ProjectCustomerLockTypeEnum.MANUAL_DONE
                || type == ProjectCustomerLockTypeEnum.BASE_TASK_DONE;
    }

    private static boolean financeVisible(ProjectCustomerLockTypeEnum type, RoleView role) {
        boolean admin = PermissionConstants.ADMIN.equals(role.base());
        if (type == ProjectCustomerLockTypeEnum.SUPPLIER_SETTLE_SUBMIT) {
            return hasSettleRead(role, admin);
        }
        if (type == ProjectCustomerLockTypeEnum.CUSTOMER_SETTLE) {
            return hasSettleRead(role, admin) && hasCustomerSettleView(role, admin);
        }
        if (type == ProjectCustomerLockTypeEnum.REIMBURSEMENT) {
            return admin || hasPrefix(role, ProjectCustomerLockAccessConstants.REIM_POINT_PREFIX);
        }
        if (type == ProjectCustomerLockTypeEnum.PROJECT_EXPENSE) {
            return admin || holds(role, ProjectCustomerLockAccessConstants.EXPENSE_POINT);
        }
        return admin || hasPrefix(role, ProjectCustomerLockAccessConstants.AR_POINT_PREFIX)
                || holds(role, ProjectCustomerLockAccessConstants.DUNNING_POINT);
    }

    private static boolean hasSettleRead(RoleView role, boolean admin) {
        return admin || hasPrefix(role, ProjectCustomerLockAccessConstants.SETTLE_POINT_PREFIX)
                || hasPrefix(role, ProjectCustomerLockAccessConstants.BILL_POINT_PREFIX);
    }

    private static boolean hasCustomerSettleView(RoleView role, boolean admin) {
        if (admin || PermissionConstants.BASE_BUSINESS.equals(role.base())
                || PermissionConstants.BASE_FINANCE.equals(role.base())) {
            return true;
        }
        return holds(role, ProjectCustomerLockAccessConstants.SETTLE_BIZ_APPROVE_POINT,
                ProjectCustomerLockAccessConstants.SETTLE_FIN_APPROVE_POINT);
    }

    private static boolean hasPrefix(RoleView role, String prefix) {
        if (role.points() == null) {
            return false;
        }
        for (String point : role.points()) {
            if (point != null && point.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean holds(RoleView role, String... points) {
        if (role.points() == null) {
            return false;
        }
        for (String point : role.points()) {
            for (String required : points) {
                if (required.equals(point)) {
                    return true;
                }
            }
        }
        return false;
    }
}
