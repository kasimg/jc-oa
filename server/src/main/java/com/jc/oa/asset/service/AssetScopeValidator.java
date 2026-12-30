package com.jc.oa.asset.service;

import com.jc.oa.asset.AssetErrorCode;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 资产写操作数据范围闸 (固资数据权限刀切片 3, governance §12.2 写侧同口径, 照
 * {@link com.jc.oa.hros.payroll.service.PayrollBatchScopeValidator} 形状):
 * 写操作的目标资产必须在操作人数据范围内 —— 使用部门落在操作人可见部门集外一律拒
 * AST-0036, 不半做 (save/remove/issue/repairClose/import/审批五单回写统一出口)。
 * 可见集与各列表收窄同源 ({@link OrgDataScopeService#visibleDeptIdsOrNull}): null =「全部」档
 * (含 admin) 直接放行; 使用部门为空 (无归属) 的行视为不可见 (白名单四条「归属解析为 null 不可见」)。
 * 只读判定不改数据; 各写口取行后一行调用, 闸在任何落库之前。
 */
@Component
@RequiredArgsConstructor
public class AssetScopeValidator {

    private final OrgDataScopeService dataScope;

    /** 整批覆盖闸: rows 的使用部门全部在操作人可见集内才放行, 否则 AST-0036 (空批天然放行) */
    public <T> void checkCoversAll(Collection<T> rows, Function<T, String> orgOf) {
        Set<Long> visible = dataScope.visibleDeptIdsOrNull();
        if (visible == null) {
            return;
        }
        Set<String> deptIds = new HashSet<>();
        visible.forEach(id -> deptIds.add(String.valueOf(id)));
        for (T row : rows) {
            String org = orgOf.apply(row);
            if (org == null || !deptIds.contains(org)) {
                throw AssetErrorCode.SCOPE_NOT_COVERED.of(org == null ? OaConstants.EMPTY : org);
            }
        }
    }

    /** 单人写闸: 目标资产使用部门必须在操作人可见集内, 否则 AST-0036 (org 空/非数字 = 无归属不可见) */
    public void checkVisible(String org) {
        Set<Long> visible = dataScope.visibleDeptIdsOrNull();
        if (visible == null) {
            return;
        }
        boolean ok = false;
        if (org != null && !org.isEmpty()) {
            try {
                ok = visible.contains(Long.valueOf(org));
            } catch (NumberFormatException ignore) { // swallow-ok: 非数字遗留 org 值视为无归属不可见, 判定照常继续
                ok = false;
            }
        }
        if (!ok) {
            throw AssetErrorCode.SCOPE_NOT_COVERED.of(org == null ? OaConstants.EMPTY : org);
        }
    }
}