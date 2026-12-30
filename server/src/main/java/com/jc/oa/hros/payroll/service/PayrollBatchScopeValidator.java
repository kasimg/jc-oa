package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import java.util.Collection;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 薪酬写操作数据范围闸 (governance §12.2, 2026-11-07 拍板):
 * 基地薪酬 (zone=2) 不吃 HQ 组织数据范围, 由基地访问范围与区隔离守卫; 管理区/保密区走 OrgDataScopeService。
 */
@Component
@RequiredArgsConstructor
public class PayrollBatchScopeValidator {

    private final OrgDataScopeService dataScope;

    /** 当前区适用的可见员工集 (基地薪酬不受 HQ 组织数据范围剪裁 = null) */
    public Set<Long> visibleEmployeeIdsOrNull() {
        return PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
    }

    /** 整批覆盖闸: rows 的员工全部在操作人数据范围内才放行, 否则 SAL-1097 (空批天然放行, 空批闸归各写口) */
    public <T> void checkCoversAll(Collection<T> rows, Function<T, Long> employeeIdOf) {
        if (PayrollZoneHolder.isBase()) {
            return;
        }
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && !rows.stream().map(employeeIdOf)
                .allMatch(id -> id != null && visible.contains(id))) {
            throw PayrollErrorCode.BATCH_SCOPE_NOT_COVERED.of();
        }
    }

    /** 单人写闸: 目标员工必须在操作人数据范围内, 否则 SAL-1097 (id null 视为不可见, 同白名单口径) */
    public void checkVisible(Long employeeId) {
        if (PayrollZoneHolder.isBase()) {
            return;
        }
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && (employeeId == null || !visible.contains(employeeId))) {
            throw PayrollErrorCode.BATCH_SCOPE_NOT_COVERED.of();
        }
    }
}
