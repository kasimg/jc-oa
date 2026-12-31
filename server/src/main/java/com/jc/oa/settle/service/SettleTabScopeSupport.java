package com.jc.oa.settle.service;

import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleConstants;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算域页签权限点与项目可见范围共用解析器（ADR 0027）。
 *
 * <p>将 {@link PointGate} 的 {@code can} 形式点位桥接至 {@link ProjectTabScopeRules} 的 {@code act:} 前缀常量，
 * 供读链（{@code settleApplies}/{@code settleBills}/{@code settleBillTabs}/{@code AiSettleApplyQueryService}）
 * 与写闸/导出（{@code SettleApplyValidator}/{@code SettleBizReturnSupport}/{@code SettleBillDocValidator}/
 * {@code SettleBillExportService}）同源复用。</p>
 */
@Component
@RequiredArgsConstructor
public class SettleTabScopeSupport {

    private final PointGate pointGate;
    private final RoleViewSource roleViews;
    private final ProjectRowsSource projectRows;

    /** 当前会话持有的项目页签权限点（act: 前缀形，供 ProjectTabScopeRules 消费） */
    public Set<String> heldProjectTabPoints() {
        return pointGate.heldPoints(ProjectTabScopeRules.ALL_POINTS);
    }

    /** 是否持有结算记录全量权限点 act:settle.record.all */
    public boolean canAccessRecordAll() {
        return pointGate.holds(SettleConstants.RECORD_ALL_POINT);
    }

    /** 是否持有结算单全量权限点 act:settle.bill.all */
    public boolean canAccessBillAll() {
        return pointGate.holds(SettleConstants.BILL_ALL_POINT);
    }

    /** 是否持有结算单商务权限点 act:settle.bill.biz */
    public boolean canAccessBillBiz() {
        return pointGate.holds(SettleConstants.BILL_BIZ_POINT);
    }

    /** 写闸/读链同源单项目判定：持有 settle.record.all 或命中项目页签权限点业务关系 */
    public boolean canTouchProject(ProjectTabScopeRules.ProjectPeople people) {
        RoleView role = roleViews.current();
        if (role == null || role.supplierSession()) {
            return false;
        }
        if (canAccessRecordAll()) {
            return true;
        }
        return ProjectTabScopeRules.matchesProject(people, role.nickname(), heldProjectTabPoints());
    }

    /** 当前会话在项目页签权限点下可见的项目编号集 */
    public Set<String> visibleProjectCodesByTabs(String nickname) {
        Set<String> held = heldProjectTabPoints();
        if (held.isEmpty()) {
            return Set.of();
        }
        return ProjectTabScopeRules.visibleProjectIds(projectRows.projectRows(), nickname, held);
    }

    /** 当前用户作为商务负责人（bizOwner/bizOwners）命中的项目编号集 */
    public Set<String> bizProjectCodes(String nickname) {
        if (nickname == null || nickname.isBlank()) {
            return Set.of();
        }
        List<?> rows = projectRows.projectRows();
        if (rows == null || rows.isEmpty()) {
            return Set.of();
        }
        return ProjectTabScopeRules.visibleProjectIds(rows, nickname, Set.of(ProjectTabScopeRules.TAB_BIZ));
    }
}
