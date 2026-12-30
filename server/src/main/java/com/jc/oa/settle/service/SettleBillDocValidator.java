package com.jc.oa.settle.service;

import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算单 Word 下载权限/范围闸: 先校验会话角色与结算读点再查单 (AUTH-403),
 * 供应商仅本档 (不存在与跨家同形 AUTH-403); 非全量范围仅限可见项目关联单;
 * 已退回单据拒绝生成 (STL-0002)。
 */
@Component
@RequiredArgsConstructor
public class SettleBillDocValidator {

    private final PointGate pointGate;
    private final RoleViewSource roleViews;
    private final ProjectRowsSource projectRows;
    private final SettleLookupService lookup;

    /** 查库前角色/读点闸: 无身份或内部无结算读点一律 AUTH-403, 不泄露单号存在性 */
    public void checkRequest() {
        RoleView role = roleViews.current();
        if (role == null) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        if (!role.supplierSession()) {
            requireReadPoint();
        }
    }

    public void checkDownloadable(SettleBillEntity bill) {
        RoleView role = roleViews.current();
        if (role == null) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        if (role.supplierSession()) {
            requireOwnSupplier(role, bill);
        } else {
            requireInternalAccess(role, bill);
        }
        if (Integer.valueOf(SettleConstants.BILL_STATUS_RETURNED).equals(bill.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }

    private void requireOwnSupplier(RoleView role, SettleBillEntity bill) {
        if (bill == null) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        Long self = SettleMapping.supIdValue(role.sid());
        if (self == null || !self.equals(bill.getSupplierId())) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
    }

    private void requireInternalAccess(RoleView role, SettleBillEntity bill) {
        if (bill == null) {
            throw SettleErrorCode.NOT_FOUND.of();
        }
        requireReadPoint();
        if (PermissionConstants.SCOPE_ALL.equals(role.scope())) {
            return;
        }
        Set<String> visible = ScopeRules.visibleProjectIds(projectRows.projectRows(),
                role.nickname(), role.base());
        List<String> codes = lookup.billProjectCodes().getOrDefault(bill.getId(), List.of());
        if (codes.stream().noneMatch(visible::contains)) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
    }

    private void requireReadPoint() {
        if (!pointGate.holds(SettleConstants.SETTLE_READ_POINTS.toArray(new String[0]))) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
    }
}
