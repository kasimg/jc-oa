package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * 执行计价明细出参 (V346): 每条明细独立维护数据类型、计价单位、队列、计价备注、项目执行参考价与完成量。
 * id/comboId 同值 (执行计价明细 id, 供应商绑定/结算行按它对位); ap = 项目执行参考价 (null = 价未定)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECTS})
public record ProjectPricingDetailView(String id, String comboId, String customerPricingId,
        String stage, String type, String unit, String queue, String remark,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object ap,
        Object baseDone, Object doneManual, Object done,
        boolean keyLocked, List<String> keyLockReasons,
        boolean deleteLocked, List<String> deleteLockReasons,
        List<String> pricedSuppliers, List<String> mountedSuppliers,
        boolean disabled, boolean available,
        List<String> pricedBases, List<String> mountedBases,
        List<ProjectPricingBaseMountView> baseMounts) {
}
